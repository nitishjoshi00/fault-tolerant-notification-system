package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.config.AppSettings;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;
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
    private final AppSettings.Limits limits;

    public UsageLimits(StringRedisTemplate redis, AppSettings settings) {
        this.redis = redis;
        this.limits = settings.limits();
    }

    public void check(NotificationChannel channel, String recipient) {
        if (!limits.enabled()) {
            return;
        }
        String today = LocalDate.now(ZoneOffset.UTC).toString();
        String month = YearMonth.now(ZoneOffset.UTC).toString();
        try {
            if (count("limit:day:" + today + ":" + Fingerprint.ofRecipient(recipient), Duration.ofDays(2)) > limits.perRecipientPerDay()) {
                throw new LimitReachedException("This recipient has had enough messages for today");
            }
            if (count("limit:month:" + month + ":" + channel, Duration.ofDays(32)) > limits.perMonth().get(channel)) {
                throw new LimitReachedException("No more " + channel + " messages this month");
            }
        } catch (DataAccessException e) {
            // The opposite choice from RateLimiter: with no counter there is no cap, and a cap protects money.
            throw new LimitReachedException("Can't check the limits right now, try again in a minute");
        }
    }

    /** Stops one visitor from sending codes to a long list of strangers. */
    public void checkVisitor(String ip) {
        if (!limits.enabled()) {
            return;
        }
        String today = LocalDate.now(ZoneOffset.UTC).toString();
        try {
            if (count("limit:visitor:" + today + ":" + Fingerprint.of(network(ip)), Duration.ofDays(2)) > limits.codesPerVisitorPerDay()) {
                throw new LimitReachedException("That's enough codes for one day");
            }
        } catch (DataAccessException e) {
            throw new LimitReachedException("Can't check the limits right now, try again in a minute");
        }
    }

    /**
     * With IPv6 one home gets billions of addresses and can use a new one for every request, so the first
     * half of the address, which belongs to the home, is what counts.
     */
    static String network(String ip) {
        if (!ip.contains(":")) {
            return ip;
        }
        try {
            InetAddress address = InetAddress.getByName(ip);
            byte[] bytes = address.getAddress();
            return bytes.length == 16 ? HexFormat.of().formatHex(bytes, 0, 8) : address.getHostAddress();
        } catch (UnknownHostException e) {
            return ip;
        }
    }

    private long count(String key, Duration keep) {
        Long now = redis.opsForValue().increment(key);
        redis.expire(key, keep);
        return now == null ? Long.MAX_VALUE : now;
    }
}
