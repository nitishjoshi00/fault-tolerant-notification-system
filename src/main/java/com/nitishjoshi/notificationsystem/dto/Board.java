package com.nitishjoshi.notificationsystem.dto;

import java.util.List;
import java.util.Map;

/** Everything the front end draws, in one answer. */
public record Board(List<ChannelState> channels, List<NotificationView> newest) {

    public record ChannelState(String channel, boolean up, String breaker, Map<String, Long> counts) {
    }
}
