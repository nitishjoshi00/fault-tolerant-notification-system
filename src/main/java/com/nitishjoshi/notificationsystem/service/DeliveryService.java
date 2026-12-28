package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationStatus;
import com.nitishjoshi.notificationsystem.provider.RetryableDeliveryException;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** The recipe every consumer follows: claim it, wait for a free slot, send it, write down what happened. */
@Service
public class DeliveryService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryService.class);

    private final NotificationRepository notifications;
    private final ChannelRouter router;
    private final RateLimiter rateLimiter;
    private final DeliveryLedger ledger;
    private final DlqAlerter alerter;
    private final int claimSeconds;

    public DeliveryService(NotificationRepository notifications, ChannelRouter router, RateLimiter rateLimiter,
            DeliveryLedger ledger, DlqAlerter alerter, @Value("${app.delivery.claim-seconds}") int claimSeconds) {
        this.notifications = notifications;
        this.router = router;
        this.rateLimiter = rateLimiter;
        this.ledger = ledger;
        this.alerter = alerter;
        this.claimSeconds = claimSeconds;
    }

    /** Throws when the send failed. Spring Kafka sees the exception and moves the message to a retry topic. */
    public void deliver(UUID id) {
        if (notifications.claim(id, claimSeconds) == 0) {
            skipOrWait(id);
            return;
        }
        Notification notification = notifications.findById(id).orElseThrow();
        long start = System.nanoTime();
        String receipt;
        try {
            rateLimiter.waitForTurn(notification.getChannel());
            receipt = router.route(notification);
        } catch (RuntimeException e) {
            ledger.failed(notification, e, millisSince(start));
            throw e;
        }
        // Outside the try: if only this write fails, the message did go out and must not be logged as a failed send.
        ledger.sent(notification, receipt, millisSince(start));
    }

    /** The claim didn't match. Either there is nothing left to do, or another consumer is busy with it right now. */
    private void skipOrWait(UUID id) {
        Notification notification = notifications.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No notification with id " + id));
        if (notification.getStatus() == NotificationStatus.PROCESSING) {
            // That consumer may have died. Come back after its claim has run out.
            throw new RetryableDeliveryException("Another consumer has claimed " + id);
        }
        log.info("Notification {} is already {}, skipping the duplicate", id, notification.getStatus());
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
