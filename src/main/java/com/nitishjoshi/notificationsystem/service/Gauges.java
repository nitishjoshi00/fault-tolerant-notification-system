package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.repository.OutboxRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.stereotype.Component;

/**
 * The numbers that say something is wrong before anybody complains. The oldest waiting ticket is the one to put an
 * alarm on: a thousand tickets that leave within a second are fine, and one that waits for a minute isn't.
 */
@Component
public class Gauges implements MeterBinder {

    private final OutboxRepository outbox;
    private final Breakers breakers;

    public Gauges(OutboxRepository outbox, Breakers breakers) {
        this.outbox = outbox;
        this.breakers = breakers;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder("notifications.outbox.waiting", outbox, OutboxRepository::countByPublishedAtIsNull)
                .description("Tickets that Kafka has not confirmed yet").register(registry);
        Gauge.builder("notifications.outbox.oldest.seconds", outbox, OutboxRepository::ageOfOldestWaiting)
                .description("How long the oldest of them has been waiting").register(registry);
        for (NotificationChannel channel : NotificationChannel.values()) {
            Gauge.builder("notifications.breaker.closed", breakers, b -> b.state(channel).equals("CLOSED") ? 1 : 0)
                    .description("1 while we call this provider, 0 while we leave it alone")
                    .tag("channel", channel.name()).register(registry);
        }
    }
}
