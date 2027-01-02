package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.config.AppSettings;
import com.nitishjoshi.notificationsystem.repository.AccountRepository;
import com.nitishjoshi.notificationsystem.repository.AuditRepository;
import com.nitishjoshi.notificationsystem.repository.MailingRepository;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import com.nitishjoshi.notificationsystem.repository.ReceiverRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Every night: deletes old messages, demo accounts, and invitations that nobody answered, with the addresses in them. */
@Component
public class Cleaner {

    private static final Logger log = LoggerFactory.getLogger(Cleaner.class);

    /** Long enough for a holiday. After that the address is forgotten. */
    private static final int INVITATION_DAYS = 30;

    /** No addresses in there, but a table that only ever grows gets slow one day. */
    private static final int AUDIT_DAYS = 90;

    private final NotificationRepository notifications;
    private final MailingRepository mailings;
    private final AccountRepository accounts;
    private final ReceiverRepository receivers;
    private final AuditRepository audit;
    private final int keepDays;

    public Cleaner(NotificationRepository notifications, MailingRepository mailings, AccountRepository accounts,
            ReceiverRepository receivers, AuditRepository audit, AppSettings settings) {
        this.notifications = notifications;
        this.mailings = mailings;
        this.accounts = accounts;
        this.receivers = receivers;
        this.audit = audit;
        this.keepDays = settings.keepDays();
    }

    @Scheduled(cron = "0 15 3 * * *")
    public void deleteOld() {
        log.info("Deleted {} notifications, {} mailings and {} demo accounts older than {} days, and {} old invitations",
                notifications.deleteOlderThan(keepDays), mailings.deleteOlderThan(keepDays),
                accounts.deleteDemosOlderThan(keepDays), keepDays, receivers.deleteUnanswered(INVITATION_DAYS));
        audit.deleteOlderThan(AUDIT_DAYS);
    }
}
