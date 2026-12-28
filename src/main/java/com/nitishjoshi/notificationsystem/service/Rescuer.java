package com.nitishjoshi.notificationsystem.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Looks for messages whose ticket got lost after Kafka had confirmed it, for example because the broker's disk
 * died. Postgres still has the row, so it gets a new ticket. If the old one turns up after all, the claim makes
 * sure that the message still goes out once.
 */
@Component
public class Rescuer {

    private static final Logger log = LoggerFactory.getLogger(Rescuer.class);

    private final NotificationService notifications;
    private final int afterMinutes;

    public Rescuer(NotificationService notifications, @Value("${app.rescue.after-minutes}") int afterMinutes) {
        this.notifications = notifications;
        this.afterMinutes = afterMinutes;
    }

    @Scheduled(fixedDelayString = "${app.rescue.every-ms}", initialDelayString = "${app.rescue.every-ms}")
    public void rescue() {
        int count = notifications.rescueStuck(afterMinutes);
        if (count > 0) {
            log.warn("{} messages had made no progress for {} minutes and got a new ticket", count, afterMinutes);
        }
    }
}
