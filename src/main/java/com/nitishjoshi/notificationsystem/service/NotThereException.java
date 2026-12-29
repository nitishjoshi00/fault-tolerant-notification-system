package com.nitishjoshi.notificationsystem.service;

/** Turned into "404 Not Found". Also for something that exists but belongs to another account: they needn't know that it does. */
public class NotThereException extends RuntimeException {

    public NotThereException(String message) {
        super(message);
    }
}
