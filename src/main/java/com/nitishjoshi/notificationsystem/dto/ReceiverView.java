package com.nitishjoshi.notificationsystem.dto;

import com.nitishjoshi.notificationsystem.model.Account;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.model.Receiver;

import java.util.UUID;

/**
 * @param invite the secret of their link. A real account gets null, or it could press YES for somebody else. A demo
 *               account plays both sides. For push the sender has to pass the link on, and whoever opens it can only
 *               sign up their own browser.
 */
public record ReceiverView(UUID id, String name, NotificationChannel channel, String address, Receiver.Answer answer, String invite) {

    public static ReceiverView of(Receiver r, Account account) {
        boolean push = r.getChannel() == NotificationChannel.PUSH;
        return new ReceiverView(r.getId(), r.getName(), r.getChannel(), push ? null : r.getAddress(), r.getAnswer(),
                push || account.isDemo() ? r.getInvite() : null);
    }
}
