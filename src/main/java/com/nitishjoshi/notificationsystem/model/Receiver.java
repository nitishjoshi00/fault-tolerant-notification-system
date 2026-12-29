package com.nitishjoshi.notificationsystem.model;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** A person that an account may write to, once that person has said yes. */
@Entity
@Table(name = "receivers")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Receiver {

    public enum Answer { INVITED, YES, NO, BOUNCED }

    @Id
    private UUID id;
    private UUID accountId;
    private String name;

    @Enumerated(EnumType.STRING)
    private NotificationChannel channel;

    private String address;

    @Enumerated(EnumType.STRING)
    private Answer answer;

    /** The secret part of their own link. Whoever has it can answer, so a real account never gets to see it. */
    private String invite;

    private boolean removed;
    private Instant createdAt;
}
