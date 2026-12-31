package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.config.AppSettings;
import com.nitishjoshi.notificationsystem.dto.NotificationRequest;
import com.nitishjoshi.notificationsystem.model.Account;
import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.model.Receiver;
import com.nitishjoshi.notificationsystem.model.Receiver.Answer;
import com.nitishjoshi.notificationsystem.provider.PermanentDeliveryException;
import com.nitishjoshi.notificationsystem.repository.ReceiverRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The people an account may write to. Adding somebody sends them one fixed question and nothing else. Only their
 * own YES, pressed on a page that only they have the link to, opens the way. The same link says STOP later.
 */
@Service
public class Receivers {

    private static final int MOST = 50;

    private final ReceiverRepository receivers;
    private final NotificationService notifications;
    private final RecipientRules rules;
    private final Bounces bounces;
    private final UsageLimits limits;
    private final String site;

    public Receivers(ReceiverRepository receivers, NotificationService notifications, RecipientRules rules,
            Bounces bounces, UsageLimits limits, AppSettings settings) {
        this.receivers = receivers;
        this.notifications = notifications;
        this.rules = rules;
        this.bounces = bounces;
        this.limits = limits;
        this.site = settings.site();
    }

    public List<Receiver> of(Account account) {
        return receivers.findByAccountIdAndRemovedFalseOrderByCreatedAt(account.getId());
    }

    /** Saves them and sends the question. For push there is no address to send it to, so the sender passes the link on. */
    @Transactional
    public Receiver add(Account account, String name, NotificationChannel channel, String given) {
        String address = channel == NotificationChannel.PUSH ? null : tidy(given);
        if (address != null) {
            Optional<Receiver> known = receivers.findByAccountIdAndChannelAndAddress(account.getId(), channel, address);
            if (known.isPresent()) {
                return backOnTheList(known.get());
            }
            String problem = rules.problem(channel, address);
            if (problem != null) {
                throw new IllegalArgumentException(problem);
            }
            bounces.check(channel, address);
        }
        if (receivers.countByAccountId(account.getId()) >= MOST) {
            throw new IllegalArgumentException("One account can have " + MOST + " receivers");
        }
        Receiver saved = receivers.saveAndFlush(Receiver.builder().id(UUID.randomUUID()).accountId(account.getId())
                .name(name.trim()).channel(channel).address(address).answer(Answer.INVITED).invite(Secrets.next(12))
                .createdAt(Instant.now()).build());
        if (address != null) {
            if (!account.isDemo()) {
                limits.check(channel, address);
            }
            notifications.accept(new NotificationRequest(address, channel, null, null, "invite",
                    Map.of("sender", account.getName(), "link", link(saved)), null), null, account.isDemo());
        }
        return saved;
    }

    /** They were invited before, and one question is enough. Otherwise "remove, add, remove, add" would be a way to pester. */
    private Receiver backOnTheList(Receiver r) {
        switch (r.getAnswer()) {
            case NO -> throw new IllegalArgumentException("They said no. Only they can change that, with the link they have");
            case BOUNCED -> throw new IllegalArgumentException("Messages to this address came back, so nothing more is sent to it");
            default -> receivers.setRemoved(r.getId(), r.getAccountId(), false);
        }
        return receivers.findById(r.getId()).orElseThrow();
    }

    public void remove(Account account, UUID id) {
        if (receivers.setRemoved(id, account.getId(), true) == 0) {
            throw new NotThereException("There is nobody like that on your list");
        }
    }

    /** For the page behind the link. */
    public Receiver invited(String invite) {
        return receivers.findByInvite(invite).orElseThrow(() -> new NotThereException("This link doesn't work any more"));
    }

    /** YES or NO, as often as they like. */
    public Receiver answer(String invite, boolean yes, String subscription) {
        Receiver r = invited(invite);
        boolean push = r.getChannel() == NotificationChannel.PUSH;
        if (!yes) {
            receivers.setAnswer(r.getId(), Answer.NO.name(), null);
        } else if (push) {
            // A new subscription starts afresh, even if the old one had stopped working.
            String problem = subscription == null ? "The browser didn't allow push" : rules.problem(r.getChannel(), subscription);
            if (problem != null) {
                throw new IllegalArgumentException(problem);
            }
            receivers.setAnswer(r.getId(), Answer.YES.name(), subscription);
        } else {
            bounces.check(r.getChannel(), r.getAddress());
            receivers.setAnswer(r.getId(), Answer.YES.name(), null);
        }
        return invited(invite);
    }

    /**
     * The last look before a message leaves. It may have waited behind a slow provider for minutes, and whoever
     * pressed STOP in that time must not get it.
     */
    public void checkStillYes(Notification n) {
        if (n.getReceiverId() == null) {
            return; // not from an account's list
        }
        Answer now = receivers.findById(n.getReceiverId()).map(Receiver::getAnswer).orElse(Answer.NO);
        if (now != Answer.YES) {
            throw new PermanentDeliveryException(now == Answer.BOUNCED ? "This address doesn't work any more" : "They said stop");
        }
    }

    /** What stands after the # never reaches a server's log, only the page itself. */
    String link(Receiver r) {
        return site + "/i#" + r.getInvite();
    }

    static String tidy(String address) {
        return address == null ? "" : address.trim().toLowerCase(Locale.ROOT);
    }
}
