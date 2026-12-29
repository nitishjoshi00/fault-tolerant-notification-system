package com.nitishjoshi.notificationsystem.provider;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;

/**
 * Anybody can call a webhook's address and claim that a message bounced. Resend and Twilio sign their calls with a
 * secret that only they and we know, each in their own way. Without a secret configured, nothing is believed.
 */
public final class HookSignatures {

    private static final Duration MAX_AGE = Duration.ofMinutes(5);

    private HookSignatures() {
    }

    /** @param signatures one or more, separated by spaces: there are two while a secret is being changed */
    public static boolean fromResend(String secret, String id, String timestamp, String signatures, byte[] body, Instant now) {
        if (secret.isBlank() || id == null || timestamp == null || signatures == null) {
            return false;
        }
        try {
            // An old call that somebody recorded has a good signature too, so its age counts.
            if (Duration.between(Instant.ofEpochSecond(Long.parseLong(timestamp)), now).abs().compareTo(MAX_AGE) > 0) {
                return false;
            }
            byte[] key = Base64.getDecoder().decode(secret.substring(secret.indexOf('_') + 1));
            String expected = "v1," + sign("HmacSHA256", key, (id + "." + timestamp + ".").getBytes(StandardCharsets.UTF_8), body);
            return Arrays.stream(signatures.split(" ")).anyMatch(one -> same(expected, one));
        } catch (IllegalArgumentException e) {
            return false; // a timestamp that isn't a number, or a secret that isn't base64
        }
    }

    /** @param url exactly as Twilio was told to call it, not as it arrives here behind the proxy */
    public static boolean fromTwilio(String authToken, String url, Map<String, String> form, String signature) {
        if (authToken.isBlank() || signature == null) {
            return false;
        }
        StringBuilder all = new StringBuilder(url);
        new TreeMap<>(form).forEach((name, value) -> all.append(name).append(value));
        return same(sign("HmacSHA1", authToken.getBytes(StandardCharsets.UTF_8), all.toString().getBytes(StandardCharsets.UTF_8)), signature);
    }

    private static String sign(String algorithm, byte[] key, byte[]... parts) {
        try {
            Mac mac = Mac.getInstance(algorithm);
            mac.init(new SecretKeySpec(key, algorithm));
            for (byte[] part : parts) {
                mac.update(part);
            }
            return Base64.getEncoder().encodeToString(mac.doFinal());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean same(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
