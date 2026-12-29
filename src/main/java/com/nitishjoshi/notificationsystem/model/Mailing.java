package com.nitishjoshi.notificationsystem.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** One message to several receivers. What happened to each of them is in their own Notification. */
@Entity
@Table(name = "mailings")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Mailing {

    @Id
    private UUID id;
    private UUID accountId;
    private String subject;
    private String content;
    private String requestKey;
    private String requestHash;
    private Instant createdAt;
}
