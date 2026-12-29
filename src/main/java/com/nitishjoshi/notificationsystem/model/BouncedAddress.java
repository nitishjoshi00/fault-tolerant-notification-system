package com.nitishjoshi.notificationsystem.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "bounced_addresses")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class BouncedAddress {

    @Id
    private String addressHash;
    private String reason;
    private Instant createdAt;
}
