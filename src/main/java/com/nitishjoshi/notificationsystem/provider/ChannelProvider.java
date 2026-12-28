package com.nitishjoshi.notificationsystem.provider;

import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;

/** One company that can deliver one channel. To add WhatsApp, add a class; nothing else changes. */
public interface ChannelProvider {

    NotificationChannel channel();

    /**
     * Sends it and returns the provider's own id for the message.
     *
     * @throws RetryableDeliveryException  if a later try could work
     * @throws PermanentDeliveryException if it never will
     */
    String send(Notification notification);
}
