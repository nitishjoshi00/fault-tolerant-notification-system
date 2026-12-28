package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Deletes old notifications every night, with the addresses and messages in them. */
@Component
public class Cleaner {

    private static final Logger log = LoggerFactory.getLogger(Cleaner.class);

    private final NotificationRepository notifications;
    private final int keepDays;

    public Cleaner(NotificationRepository notifications, @Value("${app.keep-days}") int keepDays) {
        this.notifications = notifications;
        this.keepDays = keepDays;
    }

    @Scheduled(cron = "0 15 3 * * *")
    public void deleteOld() {
        log.info("Deleted {} notifications older than {} days", notifications.deleteOlderThan(keepDays), keepDays);
    }
}
