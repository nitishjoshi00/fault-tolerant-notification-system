package com.nitishjoshi.notificationsystem.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;
import java.util.UUID;

/** One message, and who gets it. Shorter than a Notification may be, because the stop link goes underneath. */
public record MailingRequest(
        @NotEmpty @Size(max = 50) Set<@NotNull UUID> receivers,
        @Size(max = 100) String subject,
        @NotBlank @Size(max = 700) String content) {
}
