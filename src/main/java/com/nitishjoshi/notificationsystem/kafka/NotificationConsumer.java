package com.nitishjoshi.notificationsystem.kafka;

import com.nitishjoshi.notificationsystem.service.DeliveryService;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** Three chefs, one per rail, each in its own consumer group. They all follow the same recipe. */
@Service
public class NotificationConsumer {

    private final DeliveryService deliveryService;

    public NotificationConsumer(DeliveryService deliveryService) {
        this.deliveryService = deliveryService;
    }

    @WithRetries
    @KafkaListener(topics = Topics.EMAIL, groupId = "email-senders", concurrency = "${app.kafka.partitions}")
    public void email(String message) {
        deliveryService.deliver(UUID.fromString(message));
    }

    @WithRetries
    @KafkaListener(topics = Topics.SMS, groupId = "sms-senders", concurrency = "${app.kafka.partitions}")
    public void sms(String message) {
        deliveryService.deliver(UUID.fromString(message));
    }

    @WithRetries
    @KafkaListener(topics = Topics.PUSH, groupId = "push-senders", concurrency = "${app.kafka.partitions}")
    public void push(String message) {
        deliveryService.deliver(UUID.fromString(message));
    }

    @DltHandler
    public void dead(String message) {
        deliveryService.giveUp(message);
    }
}
