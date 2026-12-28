package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lets an admin take a provider down on purpose, to see the system cope.
 * Kept in memory: with two copies of the app running, each has its own switches.
 */
@Component
public class ChannelSwitches {

    private final Set<NotificationChannel> off = ConcurrentHashMap.newKeySet();

    public boolean isUp(NotificationChannel channel) {
        return !off.contains(channel);
    }

    public void set(NotificationChannel channel, boolean up) {
        if (up) {
            off.remove(channel);
        } else {
            off.add(channel);
        }
    }
}
