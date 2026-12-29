package com.nitishjoshi.notificationsystem.provider;

import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;
import java.util.UUID;

/**
 * Sends nothing. It writes to the log, so the whole system can run without any account or bill.
 *
 * Two made-up addresses always fail, the way test cards do in a shop: they show what a sender sees when
 * an address doesn't exist, without writing to a real one.
 */
public class SimulatedProvider implements ChannelProvider {

    private static final Logger log = LoggerFactory.getLogger(SimulatedProvider.class);

    private static final Set<String> NOBODY = Set.of("nobody@example.com", "+353870000000");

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
        if (NOBODY.contains(n.getRecipient())) {
            throw new AddressGoneException("This address doesn't exist");
        }
        log.info("[simulated] {} for notification {}", channel, n.getId());
        return "simulated-" + UUID.randomUUID();
    }
}
