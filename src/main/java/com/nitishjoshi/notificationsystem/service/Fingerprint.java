package com.nitishjoshi.notificationsystem.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** A short hash, so that Redis never holds an address, a number, a code or a token itself. */
final class Fingerprint {

    private Fingerprint() {
    }

    static String of(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String ofRecipient(String recipient) {
        return of(recipient.trim().toLowerCase());
    }
}
