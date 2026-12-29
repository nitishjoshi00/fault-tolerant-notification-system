package com.nitishjoshi.notificationsystem.dto;

import java.util.List;
import java.util.Map;

/** The state of the whole system. Visitors get it without the newest messages, which belong to other people. */
public record Board(List<ChannelState> channels, List<NotificationView> newest) {

    public record ChannelState(String channel, boolean up, String breaker, Map<String, Long> counts) {
    }
}
