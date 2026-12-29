package com.nitishjoshi.notificationsystem.service;

import java.security.SecureRandom;
import java.util.Base64;

/** Random text that nobody can guess, safe to put in a link. 12 bytes already make 79 billion billion billion of them. */
final class Secrets {

    private static final SecureRandom RANDOM = new SecureRandom();

    private Secrets() {
    }

    static String next(int bytes) {
        byte[] all = new byte[bytes];
        RANDOM.nextBytes(all);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(all);
    }

    static int below(int max) {
        return RANDOM.nextInt(max);
    }
}
