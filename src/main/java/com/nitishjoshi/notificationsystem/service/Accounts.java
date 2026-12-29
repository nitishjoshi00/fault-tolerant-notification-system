package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.model.Account;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.repository.AccountRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Logging in without a password: whoever can read the code in that inbox owns it. */
@Service
public class Accounts {

    private final AccountRepository accounts;
    private final Verifications verifications;
    private final Sessions sessions;

    public Accounts(AccountRepository accounts, Verifications verifications, Sessions sessions) {
        this.accounts = accounts;
        this.verifications = verifications;
        this.sessions = sessions;
    }

    /** Everything works, and nothing leaves the server: see ChannelRouter. */
    public Account openDemo(String name) {
        return save(null, name, true);
    }

    /** Checks the code from the email. The first time also makes the account. */
    public Account open(String email, String code, String name) {
        String address = Receivers.tidy(email);
        verifications.confirm(NotificationChannel.EMAIL, address, code);
        return accounts.findByEmail(address).orElseGet(() -> {
            try {
                return save(address, name, false);
            } catch (DataIntegrityViolationException e) {
                return accounts.findByEmail(address).orElseThrow(() -> e); // two windows, one moment
            }
        });
    }

    public Optional<Account> loggedIn(String token) {
        return sessions.accountOf(token).flatMap(accounts::findById);
    }

    private Account save(String email, String name, boolean demo) {
        return accounts.saveAndFlush(Account.builder().id(UUID.randomUUID()).email(email).name(name.trim()).demo(demo)
                .createdAt(Instant.now()).build());
    }
}
