package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.provider.ChannelProvider;
import com.nitishjoshi.notificationsystem.provider.RetryableDeliveryException;
import com.nitishjoshi.notificationsystem.provider.SimulatedProvider;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.springframework.stereotype.Service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Picks the provider for a channel. Spring hands over every ChannelProvider it finds,
 * so this class doesn't change when a provider is added or swapped.
 */
@Service
public class ChannelRouter {

    private final Map<NotificationChannel, ChannelProvider> providers = new EnumMap<>(NotificationChannel.class);
    /** For demo accounts. They use everything up to this point, and here their messages stop. */
    private final Map<NotificationChannel, ChannelProvider> demo = new EnumMap<>(NotificationChannel.class);
    private final ChannelSwitches switches;
    private final Breakers breakers;

    public ChannelRouter(List<ChannelProvider> providers, ChannelSwitches switches, Breakers breakers) {
        for (ChannelProvider provider : providers) {
            if (this.providers.put(provider.channel(), provider) != null) {
                throw new IllegalStateException("Two providers for " + provider.channel());
            }
        }
        for (NotificationChannel channel : NotificationChannel.values()) {
            if (!this.providers.containsKey(channel)) {
                throw new IllegalStateException("No provider for " + channel);
            }
            demo.put(channel, new SimulatedProvider(channel));
        }
        this.switches = switches;
        this.breakers = breakers;
    }

    /** Sends it and returns the provider's id for the message. */
    public String route(Notification notification) {
        NotificationChannel channel = notification.getChannel();
        try {
            return breakers.of(channel).executeSupplier(() -> {
                if (!switches.isUp(channel)) {
                    throw new RetryableDeliveryException(channel + " is switched off");
                }
                return (notification.isSimulated() ? demo : providers).get(channel).send(notification);
            });
        } catch (CallNotPermittedException e) {
            throw new RetryableDeliveryException(channel + " has failed too often, not calling it for a few seconds");
        }
    }
}
