package com.nitishjoshi.notificationsystem.dto;

import com.nitishjoshi.notificationsystem.model.NotificationChannel;

public record NotificationRequest(
        String recipient,
        NotificationChannel channel,
        String content) {
}