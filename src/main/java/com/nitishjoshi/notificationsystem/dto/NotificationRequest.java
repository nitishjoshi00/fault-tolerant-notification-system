package com.nitishjoshi.notificationsystem.dto;

import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Map;

/** Either write the content yourself, or name a template and give it data. */
public record NotificationRequest(
        @NotBlank @Size(max = 2000) String recipient,
        @NotNull NotificationChannel channel,
        @Size(max = 200) String subject,
        @Size(max = 1000) String content,
        @Size(max = 50) String template,
        Map<String, String> data) {

    @AssertTrue(message = "Send either content or a template")
    public boolean isContentOrTemplate() {
        boolean hasContent = content != null && !content.isBlank();
        return hasContent != (template != null);
    }
}
