package com.nitishjoshi.notificationsystem.provider;

/** It failed this time and may work later: a timeout, a rate limit, a provider that is down. */
public class RetryableDeliveryException extends RuntimeException {

    public RetryableDeliveryException(String message) {
        super(message);
    }
}
