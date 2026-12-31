package com.nitishjoshi.notificationsystem.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * Only getters. Lombok's @Data would also write a toString() with the address and the message in it, ready for
 * the first log line that prints a notification, and setters that go around the SQL in NotificationRepository.
 */
@Entity
@Table(name = "notifications")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Notification {

    @Id
    private UUID id;

    private String recipient;

    @Enumerated(EnumType.STRING)
    private NotificationChannel channel;

    private String subject;
    private String content;

    @Enumerated(EnumType.STRING)
    private NotificationStatus status;

    private int retryCount;
    private String lastError;
    private String providerMessageId;
    private String idempotencyKey;
    private String requestHash;
    private UUID mailingId;
    private UUID receiverId;
    private boolean simulated;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant sentAt;
    private Instant expiresAt;
}
