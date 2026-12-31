package com.nitishjoshi.notificationsystem.dto;

import com.nitishjoshi.notificationsystem.model.DeliveryAttempt;
import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.model.NotificationStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the outside world may see. The recipient is masked and the content is left out. */
public record NotificationView(UUID id, NotificationChannel channel, String recipient, NotificationStatus status,
        int retryCount, String lastError, Instant createdAt, Instant updatedAt, Instant sentAt, Instant expiresAt,
        List<Attempt> attempts) {

    public record Attempt(String outcome, String error, long durationMs, Instant at) {
    }

    public static NotificationView of(Notification n, List<DeliveryAttempt> attempts) {
        return new NotificationView(n.getId(), n.getChannel(), mask(n.getChannel(), n.getRecipient()), n.getStatus(),
                n.getRetryCount(), n.getLastError(), n.getCreatedAt(), n.getUpdatedAt(), n.getSentAt(), n.getExpiresAt(),
                attempts.stream().map(a -> new Attempt(a.getOutcome().name(), a.getError(), a.getDurationMs(),
                        a.getCreatedAt())).toList());
    }

    public static String mask(NotificationChannel channel, String recipient) {
        return switch (channel) {
            case EMAIL -> recipient.charAt(0) + "***" + recipient.substring(recipient.indexOf('@'));
            case SMS -> "+353 ** *** " + recipient.substring(Math.max(0, recipient.length() - 3));
            case PUSH -> "a browser";
        };
    }
}
