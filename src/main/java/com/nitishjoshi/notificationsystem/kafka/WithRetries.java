package com.nitishjoshi.notificationsystem.kafka;

import com.nitishjoshi.notificationsystem.provider.PermanentDeliveryException;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.TopicSuffixingStrategy;
import org.springframework.retry.annotation.Backoff;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The retry rules, written once for all three listeners.
 *
 * A failed message moves to notifications.email-retry-0, then -retry-1 and -retry-2, and waits there.
 * The main topic carries on with the next message in the meantime. After the last try, or straight away
 * when trying again can't help, it goes to notifications.email-dlq.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@RetryableTopic(
        attempts = "${app.retry.attempts}",
        backoff = @Backoff(delayExpression = "${app.retry.first-wait-ms}", multiplier = 2),
        exclude = {PermanentDeliveryException.class, IllegalArgumentException.class},
        numPartitions = "${app.kafka.partitions}",
        topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
        retryTopicSuffix = "-retry",
        dltTopicSuffix = "-dlq",
        kafkaTemplate = "kafkaTemplate")
public @interface WithRetries {
}
