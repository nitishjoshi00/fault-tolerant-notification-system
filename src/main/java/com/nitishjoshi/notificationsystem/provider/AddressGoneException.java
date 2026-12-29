package com.nitishjoshi.notificationsystem.provider;

/** Not just this message: the address itself doesn't exist, or its owner has switched it off. Nothing should go there again. */
public class AddressGoneException extends PermanentDeliveryException {

    public AddressGoneException(String message) {
        super(message);
    }
}
