package com.nitishjoshi.notificationsystem.kafka;

import com.nitishjoshi.notificationsystem.model.OutboxMessage;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

@Service
public class NotificationProducer {

    private final KafkaTemplate<String, String> kafkaTemplate;

    public NotificationProducer(KafkaTemplate<String, String> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    /** Only the id travels. The future completes when Kafka confirms that it has the message. */
    public CompletableFuture<?> send(OutboxMessage message) {
        String id = message.getNotificationId().toString();
        return kafkaTemplate.send(message.getTopic(), id, id);
    }
}
