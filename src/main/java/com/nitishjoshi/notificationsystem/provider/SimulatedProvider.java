package com.nitishjoshi.notificationsystem.provider;

import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;

/** Sends nothing. It writes to the log, so the whole system can run without any account or bill. */
public class SimulatedProvider implements ChannelProvider {

    private static final Logger log = LoggerFactory.getLogger(SimulatedProvider.class);

    private final NotificationChannel channel;

    public SimulatedProvider(NotificationChannel channel) {
        this.channel = channel;
    }

    @Override
    public NotificationChannel channel() {
        return channel;
    }

    @Override
    public String send(Notification n) {
        log.info("[simulated] {} for notification {}", channel, n.getId());
        return "simulated-" + UUID.randomUUID();
    }
}
