package com.nitishjoshi.notificationsystem.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * Who is logged in. The browser keeps a random token in a cookie, Redis keeps its hash and the account it stands for.
 * They are in Redis and not in the app's memory, so any copy of the app can answer the next request.
 */
@Component
public class Sessions {

    public static final Duration LIFE = Duration.ofDays(7);

    private final StringRedisTemplate redis;

    public Sessions(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public String open(UUID accountId) {
        String token = Secrets.next(32);
        redis.opsForValue().set(key(token), accountId.toString(), LIFE);
        return token;
    }

    public Optional<UUID> accountOf(String token) {
        return Optional.ofNullable(redis.opsForValue().get(key(token))).map(UUID::fromString);
    }

    public void close(String token) {
        redis.delete(key(token));
    }

    private static String key(String token) {
        return "session:" + Fingerprint.of(token);
    }
}
