package com.nitishjoshi.notificationsystem.kafka;

import com.nitishjoshi.notificationsystem.service.DatabaseAwayException;
import com.nitishjoshi.notificationsystem.service.DeliveryService;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** One listener per topic, each in its own consumer group. They all do the same: deliver, or fail and retry. */
@Service
public class NotificationConsumer {

    private final DeliveryService deliveryService;

    public NotificationConsumer(DeliveryService deliveryService) {
        this.deliveryService = deliveryService;
    }

    @WithRetries
    @KafkaListener(topics = Topics.EMAIL, groupId = "email-senders", concurrency = "${app.kafka.partitions}")
    public void email(String message) {
        orWait(() -> deliveryService.deliver(UUID.fromString(message)));
    }

    @WithRetries
    @KafkaListener(topics = Topics.SMS, groupId = "sms-senders", concurrency = "${app.kafka.partitions}")
    public void sms(String message) {
        orWait(() -> deliveryService.deliver(UUID.fromString(message)));
    }

    @WithRetries
    @KafkaListener(topics = Topics.PUSH, groupId = "push-senders", concurrency = "${app.kafka.partitions}")
    public void push(String message) {
        orWait(() -> deliveryService.deliver(UUID.fromString(message)));
    }

    @DltHandler
    public void dead(String message) {
        orWait(() -> deliveryService.giveUp(message));
    }

    /** Gives the one failure that isn't the message's fault a name of its own. DatabaseAway says what happens then. */
    private static void orWait(Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            throw DatabaseAwayException.isReasonOf(e) ? new DatabaseAwayException(e) : e;
        }
    }
}
