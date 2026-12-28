package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.provider.RetryableDeliveryException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

/** Keeps us under each provider's speed limit. The bucket lives in Redis, so all copies of the app share it. */
@Component
public class RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);

    private final StringRedisTemplate redis;
    private final Environment settings;
    private final RedisScript<Long> takeToken =
            RedisScript.of(new ClassPathResource("redis/token-bucket.lua"), Long.class);

    public RateLimiter(StringRedisTemplate redis, Environment settings) {
        this.redis = redis;
        this.settings = settings;
    }

    /**
     * Waits until it is this message's turn, however long the line is. Waiting is not a failure, so nothing
     * is thrown and no try is used up. The line can't grow without end: only consumer threads stand in it,
     * and each of them holds one message.
     */
    public void waitForTurn(NotificationChannel channel) {
        long wait = take(channel);
        if (wait == 0) {
            return;
        }
        try {
            Thread.sleep(wait);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RetryableDeliveryException("Interrupted while waiting for a slot");
        }
    }

    private long take(NotificationChannel channel) {
        String name = "app.rate." + channel.name().toLowerCase();
        try {
            return redis.execute(takeToken, List.of("rate:" + channel),
                    settings.getRequiredProperty(name + ".per-second"), settings.getRequiredProperty(name + ".burst"));
        } catch (DataAccessException e) {
            // Without Redis we may send too fast for a while. That is better than sending nothing.
            log.warn("Redis is not answering, sending without a rate limit: {}", e.toString());
            return 0;
        }
    }
}
