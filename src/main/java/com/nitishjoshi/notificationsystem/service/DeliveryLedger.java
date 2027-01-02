package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.model.AuditEntry;
import com.nitishjoshi.notificationsystem.model.DeliveryAttempt;
import com.nitishjoshi.notificationsystem.model.DeliveryAttempt.Outcome;
import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.provider.PermanentDeliveryException;
import com.nitishjoshi.notificationsystem.repository.AuditRepository;
import com.nitishjoshi.notificationsystem.repository.DeliveryAttemptRepository;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Writes the result of a try. The status and the log line are saved together or not at all. */
@Service
public class DeliveryLedger {

    private final NotificationRepository notifications;
    private final DeliveryAttemptRepository attempts;
    private final AuditRepository audit;
    private final MeterRegistry metrics;

    public DeliveryLedger(NotificationRepository notifications, DeliveryAttemptRepository attempts,
            AuditRepository audit, MeterRegistry metrics) {
        this.notifications = notifications;
        this.attempts = attempts;
        this.audit = audit;
        this.metrics = metrics;
    }

    @Transactional
    public void sent(Notification n, String receipt, long millis) {
        notifications.markSent(n.getId(), receipt);
        log(n, Outcome.SENT, null, millis);
    }

    /** @param claim the claim of this try, see NotificationRepository.markFailed */
    @Transactional
    public void failed(Notification n, UUID claim, RuntimeException problem, long millis) {
        String error = shorten(String.valueOf(problem.getMessage()));
        notifications.markFailed(n.getId(), claim, error);
        log(n, problem instanceof PermanentDeliveryException ? Outcome.REJECTED : Outcome.FAILED, error, millis);
    }

    /** True if the message is too late to be of use, and this call has put it aside. */
    @Transactional
    public boolean expired(Notification n) {
        if (n.getExpiresAt() == null || notifications.markExpired(n.getId()) == 0) {
            return false;
        }
        audit.save(AuditEntry.builder().action("EXPIRED").notificationId(n.getId()).detail(n.getLastError())
                .createdAt(Instant.now()).build());
        metrics.counter("notifications.expired", "channel", n.getChannel().name()).increment();
        return true;
    }

    /** Returns the notification if this call moved it to the DLQ, so that somebody can be told. */
    @Transactional
    public Optional<Notification> dead(UUID id) {
        if (notifications.markDead(id) == 0) {
            return Optional.empty(); // it was sent after all, or it is on the DLQ already
        }
        Notification n = notifications.findById(id).orElseThrow();
        audit.save(AuditEntry.builder().action("MOVED_TO_DLQ").notificationId(id).detail(n.getLastError())
                .createdAt(Instant.now()).build());
        metrics.counter("notifications.dlq", "channel", n.getChannel().name()).increment();
        return Optional.of(n);
    }

    private void log(Notification n, Outcome outcome, String error, long millis) {
        attempts.save(DeliveryAttempt.builder().notificationId(n.getId()).outcome(outcome).error(error)
                .durationMs(millis).createdAt(Instant.now()).build());
        metrics.timer("notifications.delivery", "channel", n.getChannel().name(), "outcome", outcome.name())
                .record(millis, TimeUnit.MILLISECONDS);
    }

    private static String shorten(String text) {
        return text.length() <= 500 ? text : text.substring(0, 500);
    }
}
