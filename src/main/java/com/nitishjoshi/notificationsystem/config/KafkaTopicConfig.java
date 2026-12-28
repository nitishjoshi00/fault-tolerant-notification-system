package com.nitishjoshi.notificationsystem.config;

import com.nitishjoshi.notificationsystem.kafka.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin.NewTopics;

/** The three main topics. Spring Kafka makes the retry topics and the DLQs from @WithRetries. */
@Configuration
public class KafkaTopicConfig {

    @Bean
    public NewTopics notificationTopics(@Value("${app.kafka.partitions}") int partitions) {
        return new NewTopics(
                topic(Topics.EMAIL, partitions),
                topic(Topics.SMS, partitions),
                topic(Topics.PUSH, partitions));
    }

    private static NewTopic topic(String name, int partitions) {
        return TopicBuilder.name(name).partitions(partitions).build();
    }
}
