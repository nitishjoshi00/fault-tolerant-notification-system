package com.nitishjoshi.notificationsystem.controller;

import com.nitishjoshi.notificationsystem.dto.MailingRequest;
import com.nitishjoshi.notificationsystem.dto.MailingView;
import com.nitishjoshi.notificationsystem.dto.ReceiverView;
import com.nitishjoshi.notificationsystem.model.Account;
import com.nitishjoshi.notificationsystem.model.Mailing;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.repository.AccountRepository;
import com.nitishjoshi.notificationsystem.service.Drafts;
import com.nitishjoshi.notificationsystem.service.Mailings;
import com.nitishjoshi.notificationsystem.service.Receivers;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** For somebody who is logged in. AccountCheck has put the account into the request before any call gets here. */
@RestController
@RequestMapping("/my")
public class MyController {

    public record NewReceiver(
            @NotBlank @Pattern(regexp = "[\\p{L}\\p{M}' -]{1,30}", message = "can have 30 letters, and no other signs") String name,
            @NotNull NotificationChannel channel,
            @Size(max = 254) String address) {
    }

    public record Wish(@NotBlank @Size(max = 500) String text) {
    }

    private final Receivers receivers;
    private final Mailings mailings;
    private final Drafts drafts;
    private final AccountRepository accounts;

    public MyController(Receivers receivers, Mailings mailings, Drafts drafts, AccountRepository accounts) {
        this.receivers = receivers;
        this.mailings = mailings;
        this.drafts = drafts;
        this.accounts = accounts;
    }

    @GetMapping("/account")
    public LoginController.Me me(@RequestAttribute Account account) {
        return LoginController.Me.of(account);
    }

    /** Takes the receivers and messages with it. */
    @DeleteMapping("/account")
    public ResponseEntity<Void> forgetMe(@RequestAttribute Account account) {
        accounts.deleteById(account.getId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/receivers")
    public List<ReceiverView> receivers(@RequestAttribute Account account) {
        return receivers.of(account).stream().map(r -> ReceiverView.of(r, account)).toList();
    }

    @PostMapping("/receivers")
    public ReceiverView add(@RequestAttribute Account account, @Valid @RequestBody NewReceiver someone) {
        return ReceiverView.of(receivers.add(account, someone.name(), someone.channel(), someone.address()), account);
    }

    @DeleteMapping("/receivers/{id}")
    public ResponseEntity<Void> remove(@RequestAttribute Account account, @PathVariable UUID id) {
        receivers.remove(account, id);
        return ResponseEntity.noContent().build();
    }

    /** Only text comes back. Nothing is saved and nothing is sent. */
    @PostMapping("/drafts")
    public Drafts.Suggestion draft(@RequestAttribute Account account, @Valid @RequestBody Wish wish) {
        return drafts.suggest(account, wish.text());
    }

    @GetMapping("/messages")
    public List<MailingView> messages(@RequestAttribute Account account) {
        return mailings.of(account);
    }

    /** The key isn't optional here: a second tap on "Send" must not write to fifty people twice. */
    @PostMapping("/messages")
    public ResponseEntity<MailingView> send(@RequestAttribute Account account, @Valid @RequestBody MailingRequest request,
            @RequestHeader("Idempotency-Key") String key) {
        if (key.isBlank() || key.length() > 80) {
            throw new IllegalArgumentException("The Idempotency-Key must have 1 to 80 characters");
        }
        Mailing mailing = mailings.findEarlier(account, key, request).orElseGet(() -> {
            try {
                return mailings.send(account, key, request);
            } catch (DataIntegrityViolationException e) {
                // Both taps arrived at the same moment and the other one won. Answer with that one.
                return mailings.findEarlier(account, key, request).orElseThrow(() -> e);
            }
        });
        return ResponseEntity.accepted().body(mailings.view(account, mailing));
    }

    @PostMapping("/messages/{id}/retry")
    public Map<String, Integer> retry(@RequestAttribute Account account, @PathVariable UUID id) {
        return Map.of("again", mailings.retryFailed(account, id));
    }
}
