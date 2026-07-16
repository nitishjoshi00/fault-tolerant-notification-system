package com.nitishjoshi.notificationsystem.kafka;

import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationStatus;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import com.nitishjoshi.notificationsystem.service.ChannelRouter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

@Service
public class NotificationConsumer {

    private static final Logger log = LoggerFactory.getLogger(NotificationConsumer.class);

    private final NotificationRepository notificationRepository;
    private final ChannelRouter channelRouter;

    public NotificationConsumer(NotificationRepository notificationRepository,
            ChannelRouter channelRouter) {
        this.notificationRepository = notificationRepository;
        this.channelRouter = channelRouter;
    }

    @KafkaListener(topics = "notifications", groupId = "notification-service")
    public void consume(String message) {
        Long notificationId = Long.valueOf(message);
        log.info("Received notification id {} from topic", notificationId);

        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new RuntimeException("Notification not found: " + notificationId));

        if (notification.getStatus() == NotificationStatus.SENT) {
            log.info("Notification id {} already SENT, skipping duplicate", notificationId);
            return;
        }

        try {
            channelRouter.route(notification);
        } catch (Exception e) {
            notification.setRetryCount(notification.getRetryCount() + 1);
            notificationRepository.save(notification);
            throw e;
        }

        notification.setStatus(NotificationStatus.SENT);
        notificationRepository.save(notification);

        log.info("Notification id {} marked SENT", notificationId);
    }
}