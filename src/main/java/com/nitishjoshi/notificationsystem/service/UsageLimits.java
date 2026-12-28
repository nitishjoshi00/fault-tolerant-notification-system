package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.HexFormat;

/** The caps that protect the bill, and people who never asked for our messages. Checked before accepting one. */
@Component
public class UsageLimits {

    /** Turned into "429 Too Many Requests" for the caller. */
    public static class LimitReachedException extends RuntimeException {
        public LimitReachedException(String message) {
            super(message);
        }
    }

    private final StringRedisTemplate redis;
    private final Environment settings;
    private final boolean enabled;
    private final long perRecipient;

    public UsageLimits(StringRedisTemplate redis, Environment settings,
            @Value("${app.limits.enabled}") boolean enabled,
            @Value("${app.limits.per-recipient-per-day}") long perRecipient) {
        this.redis = redis;
        this.settings = settings;
        this.enabled = enabled;
        this.perRecipient = perRecipient;
    }

    public void check(NotificationChannel channel, String recipient) {
        if (!enabled) {
            return;
        }
        long perMonth = settings.getRequiredProperty(
                "app.limits.per-month." + channel.name().toLowerCase(), Long.class);
        String today = LocalDate.now(ZoneOffset.UTC).toString();
        String month = YearMonth.now(ZoneOffset.UTC).toString();
        try {
            if (count("limit:day:" + today + ":" + fingerprint(recipient), Duration.ofDays(2)) > perRecipient) {
                throw new LimitReachedException("This recipient has had enough messages for today");
            }
            if (count("limit:month:" + month + ":" + channel, Duration.ofDays(32)) > perMonth) {
                throw new LimitReachedException("No more " + channel + " messages this month");
            }
        } catch (DataAccessException e) {
            // The opposite choice from RateLimiter: with no counter there is no cap, and a cap protects money.
            throw new LimitReachedException("Can't check the limits right now, try again in a minute");
        }
    }

    private long count(String key, Duration keep) {
        Long now = redis.opsForValue().increment(key);
        redis.expire(key, keep);
        return now == null ? Long.MAX_VALUE : now;
    }

    /** Redis never holds the address or number itself. */
    private static String fingerprint(String recipient) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(recipient.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
