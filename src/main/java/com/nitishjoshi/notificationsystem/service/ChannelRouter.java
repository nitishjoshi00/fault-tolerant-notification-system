package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class ChannelRouter {

    private static final Logger log = LoggerFactory.getLogger(ChannelRouter.class);

    public void route(Notification notification) {
        NotificationChannel channel = notification.getChannel();

        switch (channel) {
            case EMAIL -> sendEmail(notification);
            case SMS -> sendSms(notification);
            case PUSH -> sendPush(notification);
        }
    }

    private void sendEmail(Notification notification) {
        log.info("EMAIL sent to {} : {}", notification.getRecipient(), notification.getContent());
    }

    private void sendSms(Notification notification) {
        log.info("SMS sent to {} : {}", notification.getRecipient(), notification.getContent());
    }

    private void sendPush(Notification notification) {
        log.info("PUSH sent to {} : {}", notification.getRecipient(), notification.getContent());
    }
}