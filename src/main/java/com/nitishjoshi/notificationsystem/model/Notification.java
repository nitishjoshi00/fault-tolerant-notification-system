package com.nitishjoshi.notificationsystem.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notifications")
@Data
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
    private Instant createdAt;
    private Instant updatedAt;
    private Instant sentAt;
}
