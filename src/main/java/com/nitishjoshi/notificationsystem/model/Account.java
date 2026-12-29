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

/** Somebody who can log in. There is no password anywhere: a code goes to the address, see LoginController. */
@Entity
@Table(name = "accounts")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Account {

    @Id
    private UUID id;
    private String email;
    private String name;
    private boolean demo;
    private Instant createdAt;
}
