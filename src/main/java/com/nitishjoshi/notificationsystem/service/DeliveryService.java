package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.config.AppSettings;
import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationStatus;
import com.nitishjoshi.notificationsystem.provider.AddressGoneException;
import com.nitishjoshi.notificationsystem.provider.RetryableDeliveryException;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** What every consumer does with a message: wait for a free slot, claim it, send it, write down what happened. */
@Service
public class DeliveryService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryService.class);

    private final NotificationRepository notifications;
    private final ChannelRouter router;
    private final RateLimiter rateLimiter;
    private final DeliveryLedger ledger;
    private final DlqAlerter alerter;
    private final Receivers receivers;
    private final Bounces bounces;
    private final int claimSeconds;

    public DeliveryService(NotificationRepository notifications, ChannelRouter router, RateLimiter rateLimiter,
            DeliveryLedger ledger, DlqAlerter alerter, Receivers receivers, Bounces bounces, AppSettings settings) {
        this.notifications = notifications;
        this.router = router;
        this.rateLimiter = rateLimiter;
        this.ledger = ledger;
        this.alerter = alerter;
        this.receivers = receivers;
        this.bounces = bounces;
        this.claimSeconds = settings.delivery().claimSeconds();
    }

    /** Throws when the send failed. Spring Kafka sees the exception and moves the message to a retry topic. */
    public void deliver(UUID id) {
        Notification notification = notifications.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No notification with id " + id));
        if (isFinished(notification.getStatus())) {
            log.info("Notification {} is already {}, skipping the duplicate", id, notification.getStatus());
            return;
        }
        // Before the claim, because a claim runs out and the line for a slot can be long.
        rateLimiter.waitForTurn(notification.getChannel());
        if (ledger.expired(notification)) {
            log.info("Notification {} is too late to be of use, not sending it", id);
            return;
        }
        UUID claim = UUID.randomUUID();
        if (notifications.claim(id, claim, claimSeconds) == 0) {
            finishedOrBusy(id);
            return;
        }
        long start = System.nanoTime();
        String receipt;
        try {
            receivers.checkStillYes(notification);
            receipt = router.route(notification);
        } catch (RuntimeException e) {
            ledger.failed(notification, claim, e, millisSince(start));
            if (e instanceof AddressGoneException) {
                bounces.gone(notification, e.getMessage());
            }
            throw e;
        }
        // Outside the try: if only this write fails, the message did go out and must not be logged as a failed send.
        ledger.sent(notification, receipt, millisSince(start));
    }

    /** The claim didn't match. Another consumer finished the message while this one waited, or is busy with it now. */
    private void finishedOrBusy(UUID id) {
        NotificationStatus status = notifications.findById(id).orElseThrow().getStatus();
        if (!isFinished(status)) {
            // That consumer may have died. Come back after its claim has run out.
            throw new RetryableDeliveryException("Another consumer has claimed " + id);
        }
        log.info("Notification {} is already {}, skipping the duplicate", id, status);
    }

    private static boolean isFinished(NotificationStatus status) {
        return status == NotificationStatus.SENT || status == NotificationStatus.BOUNCED
                || status == NotificationStatus.EXPIRED || status == NotificationStatus.DLQ;
    }

    /** Called for every message on a DLQ. */
    public void giveUp(String message) {
        UUID id;
        try {
            id = UUID.fromString(message);
        } catch (IllegalArgumentException e) {
            log.error("A message on the DLQ is not a notification id, ignoring it");
            return;
        }
        ledger.dead(id).ifPresent(alerter::alert);
    }

    private static long millisSince(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }
}
