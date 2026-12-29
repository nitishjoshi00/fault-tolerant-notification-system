package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.model.BouncedAddress;
import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.model.Receiver.Answer;
import com.nitishjoshi.notificationsystem.repository.BouncedAddressRepository;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import com.nitishjoshi.notificationsystem.repository.ReceiverRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Remembers the addresses that don't work. A sender who keeps writing to dead mailboxes looks like a spammer, and
 * soon the mails to everybody else end up in the spam folder too.
 */
@Service
public class Bounces {

    private final BouncedAddressRepository bounced;
    private final NotificationRepository notifications;
    private final ReceiverRepository receivers;

    public Bounces(BouncedAddressRepository bounced, NotificationRepository notifications, ReceiverRepository receivers) {
        this.bounced = bounced;
        this.notifications = notifications;
        this.receivers = receivers;
    }

    /** This one message didn't arrive. A full mailbox is no reason to give up on the address. */
    public void cameBack(String receipt, String reason) {
        notifications.markBounced(receipt, reason);
    }

    /** Nothing goes to this address any more, from anybody. */
    @Transactional
    public void gone(NotificationChannel channel, String address, String reason) {
        String tidy = channel == NotificationChannel.PUSH ? address : Receivers.tidy(address);
        bounced.save(new BouncedAddress(hash(channel, tidy), reason, Instant.now()));
        receivers.markBounced(channel.name(), tidy);
    }

    /** Found out while sending. What a demo account makes up only counts on its own list. */
    public void gone(Notification n, String reason) {
        if (!n.isSimulated()) {
            gone(n.getChannel(), n.getRecipient(), reason);
        } else if (n.getReceiverId() != null) {
            receivers.setAnswer(n.getReceiverId(), Answer.BOUNCED.name(), null);
        }
    }

    /** Asked before a message, a code or an invitation is accepted. */
    public void check(NotificationChannel channel, String address) {
        if (bounced.existsById(hash(channel, address))) {
            throw new IllegalArgumentException("Messages to this address came back, so nothing more is sent to it");
        }
    }

    private static String hash(NotificationChannel channel, String address) {
        return Fingerprint.of(channel + ":" + Fingerprint.ofRecipient(address));
    }
}
