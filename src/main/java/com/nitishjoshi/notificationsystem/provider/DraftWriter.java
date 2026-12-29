package com.nitishjoshi.notificationsystem.provider;

import com.nitishjoshi.notificationsystem.model.NotificationChannel;

/**
 * Turns "tell them training is at seven" into a message, and suggests how to send it. It gets the wish and nothing
 * else: no names, no addresses. It can't send anything either, it only returns text for a person to read.
 */
public interface DraftWriter {

    record Draft(NotificationChannel channel, String subject, String text) {
    }

    /** Turned into "503": the help is away, and the box still takes what people write themselves. */
    class NoDraftException extends RuntimeException {
        public NoDraftException() {
            super("The writing help isn't answering. You can write it yourself, everything else works");
        }
    }

    Draft write(String wish);
}
