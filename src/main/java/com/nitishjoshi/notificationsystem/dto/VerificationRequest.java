package com.nitishjoshi.notificationsystem.dto;

import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The code is empty when asking for one, and filled in when confirming. */
public record VerificationRequest(
        @NotNull NotificationChannel channel,
        @NotBlank @Size(max = 254) String recipient,
        @Pattern(regexp = "\\d{6}", message = "The code has six digits") String code) {
}
