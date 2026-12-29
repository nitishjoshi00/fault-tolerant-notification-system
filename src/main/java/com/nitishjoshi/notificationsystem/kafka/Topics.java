package com.nitishjoshi.notificationsystem.kafka;

import com.nitishjoshi.notificationsystem.model.NotificationChannel;

/** One topic per channel, so a slow SMS provider never holds up the emails. */
public final class Topics {

    public static final String EMAIL = "notifications.email";
    public static final String SMS = "notifications.sms";
    public static final String PUSH = "notifications.push";

    private Topics() {
    }

    public static String of(NotificationChannel channel) {
        return switch (channel) {
            case EMAIL -> EMAIL;
            case SMS -> SMS;
            case PUSH -> PUSH;
        };
    }
}
