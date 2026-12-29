package com.nitishjoshi.notificationsystem.controller;

import com.nitishjoshi.notificationsystem.config.AppSettings;
import com.nitishjoshi.notificationsystem.dto.NotificationView;
import com.nitishjoshi.notificationsystem.model.Account;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.model.Receiver;
import com.nitishjoshi.notificationsystem.repository.AccountRepository;
import com.nitishjoshi.notificationsystem.service.Receivers;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * For the page behind an invitation. No login: having the link is the proof that the message reached you.
 *
 * Opening it changes nothing, only the buttons do. Mail programs open every link in a message to look for
 * viruses, and a link that says yes by itself would let them agree in your name.
 */
@RestController
@RequestMapping("/invitations/{invite}")
public class InvitationController {

    public record Invitation(String from, String name, NotificationChannel channel, String address, Receiver.Answer answer, String pushKey) {
    }

    /** @param subscription only for push: what the browser hands over when they allow it */
    public record Reply(boolean yes, @Size(max = 2000) String subscription) {
    }

    private final Receivers receivers;
    private final AccountRepository accounts;
    private final String pushKey;

    public InvitationController(Receivers receivers, AccountRepository accounts, AppSettings settings) {
        this.receivers = receivers;
        this.accounts = accounts;
        this.pushKey = settings.push().publicKey();
    }

    @GetMapping
    public Invitation look(@PathVariable String invite) {
        return view(receivers.invited(invite));
    }

    @PostMapping
    public Invitation answer(@PathVariable String invite, @Valid @RequestBody Reply reply) {
        return view(receivers.answer(invite, reply.yes(), reply.subscription()));
    }

    private Invitation view(Receiver r) {
        String from = accounts.findById(r.getAccountId()).map(Account::getName).orElse("");
        return new Invitation(from, r.getName(), r.getChannel(),
                r.getAddress() == null ? null : NotificationView.mask(r.getChannel(), r.getAddress()), r.getAnswer(), pushKey);
    }
}
