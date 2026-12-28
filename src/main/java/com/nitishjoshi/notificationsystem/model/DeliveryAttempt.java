package com.nitishjoshi.notificationsystem.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "delivery_attempts")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeliveryAttempt {

    public enum Outcome { SENT, FAILED, REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private UUID notificationId;

    @Enumerated(EnumType.STRING)
    private Outcome outcome;

    private String error;
    private long durationMs;
    private Instant createdAt;
}
