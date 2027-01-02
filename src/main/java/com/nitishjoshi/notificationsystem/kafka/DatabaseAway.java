package com.nitishjoshi.notificationsystem.kafka;

import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.kafka.retrytopic.RetryTopicConfigurationSupport;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Two kinds of trouble need two kinds of patience.
 *
 * If one message fails, it waits in a retry topic and the others go on, see WithRetries. If Postgres is away, every
 * message fails, and none of them did anything wrong. So then the consumer keeps the message in its hand and asks again
 * every two seconds, for as long as it takes. No try is used up, and nothing ends on the DLQ for it.
 */
@Configuration
public class DatabaseAway extends RetryTopicConfigurationSupport {

    @Override
    protected void configureBlockingRetries(BlockingRetriesConfigurer blockingRetries) {
        blockingRetries
                .retryOn(DataAccessResourceFailureException.class, CannotCreateTransactionException.class)
                .backOff(new FixedBackOff(2000, FixedBackOff.UNLIMITED_ATTEMPTS));
    }
}
