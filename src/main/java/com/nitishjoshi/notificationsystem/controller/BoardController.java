package com.nitishjoshi.notificationsystem.controller;

import com.nitishjoshi.notificationsystem.dto.Board;
import com.nitishjoshi.notificationsystem.dto.Board.ChannelState;
import com.nitishjoshi.notificationsystem.dto.NotificationView;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository.StatusCount;
import com.nitishjoshi.notificationsystem.service.Breakers;
import com.nitishjoshi.notificationsystem.service.ChannelSwitches;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
public class BoardController {

    private final NotificationRepository notifications;
    private final ChannelSwitches switches;
    private final Breakers breakers;

    public BoardController(NotificationRepository notifications, ChannelSwitches switches, Breakers breakers) {
        this.notifications = notifications;
        this.switches = switches;
        this.breakers = breakers;
    }

    @GetMapping("/board")
    public Board board() {
        return new Board(channels(), List.of());
    }

    @GetMapping("/admin/board")
    public Board fullBoard() {
        return new Board(channels(), notifications.findNewest(30).stream()
                .map(n -> NotificationView.of(n, List.of())).toList());
    }

    private List<ChannelState> channels() {
        List<StatusCount> counts = notifications.countByChannelAndStatus();
        return Arrays.stream(NotificationChannel.values())
                .map(c -> new ChannelState(c.name(), switches.isUp(c), breakers.state(c), countsOf(counts, c)))
                .toList();
    }

    private static Map<String, Long> countsOf(List<StatusCount> counts, NotificationChannel channel) {
        return counts.stream().filter(c -> c.getChannel().equals(channel.name()))
                .collect(Collectors.toMap(StatusCount::getStatus, StatusCount::getTotal));
    }
}
