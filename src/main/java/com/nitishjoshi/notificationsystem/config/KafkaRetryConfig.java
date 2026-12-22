package com.nitishjoshi.notificationsystem.config;

import com.nitishjoshi.notificationsystem.model.NotificationStatus;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

import java.util.Optional;

@Configuration
public class KafkaRetryConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaRetryConfig.class);

    @Bean
    public DefaultErrorHandler errorHandler(KafkaTemplate<String, String> kafkaTemplate,
            NotificationRepository repository) {

        ExponentialBackOffWithMaxRetries backOff = new ExponentialBackOffWithMaxRetries(3);
        backOff.setInitialInterval(2000L);
        backOff.setMultiplier(2.0);
        backOff.setMaxInterval(8000L);

        DefaultErrorHandler errorHandler = new DefaultErrorHandler((record, exception) -> {
            String notificationId = (String) record.value();
            log.error("Retries exhausted for notification id {}. Routing to DLQ.", notificationId);

            kafkaTemplate.send("notifications.dlq", notificationId);

            parseId(notificationId).flatMap(repository::findById).ifPresent(n -> {
                n.setStatus(NotificationStatus.DLQ);
                repository.save(n);
            });
        }, backOff);

        // A message that isn't a number will never parse, so retrying it only holds up the queue.
        errorHandler.addNotRetryableExceptions(NumberFormatException.class);
        return errorHandler;
    }

    private static Optional<Long> parseId(String value) {
        try {
            return Optional.of(Long.valueOf(value));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}