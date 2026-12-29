package com.nitishjoshi.notificationsystem.dto;

import com.nitishjoshi.notificationsystem.model.Mailing;
import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.model.NotificationStatus;
import com.nitishjoshi.notificationsystem.model.Receiver;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** One message and what happened to it for each person. This is how a sender learns who didn't get it, and why. */
public record MailingView(UUID id, String subject, String content, Instant createdAt, List<Line> lines) {

    public record Line(UUID receiver, String name, NotificationChannel channel, NotificationStatus status, int tries, String problem) {
    }

    public static MailingView of(Mailing m, List<Notification> messages, Map<UUID, Receiver> receivers) {
        return new MailingView(m.getId(), m.getSubject(), m.getContent(), m.getCreatedAt(), messages.stream()
                .map(n -> {
                    Receiver r = receivers.get(n.getReceiverId());
                    return new Line(n.getReceiverId(), r == null ? "Somebody you removed" : r.getName(), n.getChannel(),
                            n.getStatus(), n.getRetryCount(), n.getLastError());
                }).toList());
    }
}
