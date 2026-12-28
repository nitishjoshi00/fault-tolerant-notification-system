package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.dto.NotificationRequest;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

/**
 * Proves that an email address or a phone number belongs to the person asking.
 * They get a six digit code, type it in, and receive a token that is good for one day and that one address.
 * Without this, a stranger could use the service to send messages to anybody.
 */
@Service
public class Verifications {

    /** Turned into "403 Forbidden" for the caller. */
    public static class NotVerifiedException extends RuntimeException {
        public NotVerifiedException(String message) {
            super(message);
        }
    }

    private static final Duration CODE_LIFE = Duration.ofMinutes(10);
    private static final Duration TOKEN_LIFE = Duration.ofDays(1);
    private static final int MAX_GUESSES = 5;

    private final SecureRandom random = new SecureRandom();
    private final StringRedisTemplate redis;
    private final NotificationService notifications;
    private final boolean enabled;

    public Verifications(StringRedisTemplate redis, NotificationService notifications,
            @Value("${app.verify.enabled}") boolean enabled) {
        this.redis = redis;
        this.notifications = notifications;
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Sends a new code. It travels like any other notification, with the same retries. */
    public void start(NotificationChannel channel, String recipient) {
        String code = "%06d".formatted(random.nextInt(1_000_000));
        String key = key(channel, recipient);
        redis.opsForValue().set(key, Fingerprint.of(key + code), CODE_LIFE);
        redis.delete(key + ":guesses");
        notifications.accept(new NotificationRequest(recipient, channel, null, null, "check-code",
                Map.of("code", code)), null);
    }

    /** Returns the token, or throws. Five wrong guesses kill the code: with a million codes, guessing gets nowhere. */
    public String confirm(NotificationChannel channel, String recipient, String code) {
        String key = key(channel, recipient);
        Long guesses = redis.opsForValue().increment(key + ":guesses");
        redis.expire(key + ":guesses", CODE_LIFE);
        if (guesses == null || guesses > MAX_GUESSES) {
            redis.delete(key);
            throw new NotVerifiedException("Too many guesses. Ask for a new code.");
        }
        String expected = redis.opsForValue().get(key);
        if (expected == null) {
            throw new NotVerifiedException("That code has run out. Ask for a new one.");
        }
        if (!same(expected, Fingerprint.of(key + code))) {
            throw new NotVerifiedException("That's not the code we sent.");
        }
        redis.delete(key);
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        redis.opsForValue().set("token:" + Fingerprint.of(token), key, TOKEN_LIFE);
        return token;
    }

    /** A push subscription can only come from the browser that allowed it, so it needs no code. */
    public void require(NotificationChannel channel, String recipient, String token) {
        if (!enabled || channel == NotificationChannel.PUSH) {
            return;
        }
        String owner = token == null ? null : redis.opsForValue().get("token:" + Fingerprint.of(token));
        if (owner == null || !same(owner, key(channel, recipient))) {
            throw new NotVerifiedException("Confirm this address with a code first.");
        }
    }

    private static String key(NotificationChannel channel, String recipient) {
        return "code:" + channel + ":" + Fingerprint.ofRecipient(recipient);
    }

    private static boolean same(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
