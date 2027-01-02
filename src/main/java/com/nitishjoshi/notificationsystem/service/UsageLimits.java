package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.config.AppSettings;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.UUID;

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
            if (count("limit:day:" + today + ":" + Fingerprint.ofRecipient(recipient), 1, Duration.ofDays(2)) > limits.perRecipientPerDay()) {
                throw new LimitReachedException("This recipient has had enough messages for today");
            }
            if (count("limit:month:" + month + ":" + channel, 1, Duration.ofDays(32)) > limits.perMonth().get(channel)) {
                throw new LimitReachedException("No more " + channel + " messages this month");
            }
        } catch (DataAccessException e) {
            // The opposite choice from RateLimiter: with no counter there is no cap, and a cap protects money.
            throw cannotCount(e);
        }
    }

    /** One account can't use up what everybody shares. */
    public void checkAccount(UUID account, int messages) {
        daily("account:" + account, messages, limits.perAccountPerDay(), "That's enough messages for one day");
    }

    /** Every draft costs a little, so there is a cap for each account and one for the whole service. */
    public void checkDraft(UUID account) {
        daily("drafts:" + account, 1, limits.draftsPerAccountPerDay(), "That's enough drafts for one day. You can still write it yourself");
        if (!limits.enabled()) {
            return;
        }
        try {
            if (count("limit:drafts:" + YearMonth.now(ZoneOffset.UTC), 1, Duration.ofDays(32)) > limits.draftsPerMonth()) {
                throw new LimitReachedException("No more drafts this month. You can still write it yourself");
            }
        } catch (DataAccessException e) {
            throw cannotCount(e);
        }
    }

    /** Nobody needs a hundred demo accounts. */
    public void checkDemo(String ip) {
        daily("demo:" + Fingerprint.of(network(ip)), 1, limits.codesPerVisitorPerDay(), "That's enough demo accounts for one day");
    }

    /** Stops one visitor from sending codes to a long list of strangers. */
    public void checkVisitor(String ip) {
        daily("visitor:" + Fingerprint.of(network(ip)), 1, limits.codesPerVisitorPerDay(), "That's enough codes for one day");
    }

    private void daily(String what, int amount, long most, String refusal) {
        if (!limits.enabled()) {
            return;
        }
        try {
            if (count("limit:" + LocalDate.now(ZoneOffset.UTC) + ":" + what, amount, Duration.ofDays(2)) > most) {
                throw new LimitReachedException(refusal);
            }
        } catch (DataAccessException e) {
            throw cannotCount(e);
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

    /** Not the caller's fault, so not a 429: ApiErrors makes a 503 of it. */
    private static DataAccessResourceFailureException cannotCount(DataAccessException e) {
        return new DataAccessResourceFailureException("Redis is away, so the limits can't be checked", e);
    }

    private long count(String key, int amount, Duration keep) {
        Long now = redis.opsForValue().increment(key, amount);
        redis.expire(key, keep);
        return now == null ? Long.MAX_VALUE : now;
    }
}
