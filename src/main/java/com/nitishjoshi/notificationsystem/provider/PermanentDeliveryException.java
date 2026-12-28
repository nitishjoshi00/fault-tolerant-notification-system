package com.nitishjoshi.notificationsystem.provider;

/** Trying again can't help: a wrong address, a number that doesn't exist. Goes straight to the DLQ. */
public class PermanentDeliveryException extends RuntimeException {

    public PermanentDeliveryException(String message) {
        super(message);
    }
}
