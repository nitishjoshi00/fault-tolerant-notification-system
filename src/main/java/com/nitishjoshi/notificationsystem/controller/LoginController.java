package com.nitishjoshi.notificationsystem.controller;

import com.nitishjoshi.notificationsystem.config.AccountCheck;
import com.nitishjoshi.notificationsystem.model.Account;
import com.nitishjoshi.notificationsystem.service.Accounts;
import com.nitishjoshi.notificationsystem.service.Sessions;
import com.nitishjoshi.notificationsystem.service.UsageLimits;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * Two ways in. A demo account needs a name and sends nothing real. A real one needs an email address and the code
 * that POST /verifications sent there. There is no password to forget, to steal or to use on another site.
 */
@RestController
@RequestMapping("/login")
public class LoginController {

    /**
     * Letters only. The name goes into a message to somebody who doesn't know this service yet, and phones turn
     * anything with a dot in it into a link.
     */
    private static final String A_NAME = "[\\p{L}\\p{M}' -]{1,30}";

    public record DemoLogin(@NotBlank @Pattern(regexp = A_NAME, message = "can have 30 letters, and no other signs") String name) {
    }

    public record Login(
            @NotBlank @Size(max = 254) String email,
            @NotNull @Pattern(regexp = "\\d{6}", message = "The code has six digits") String code,
            @NotBlank @Pattern(regexp = A_NAME, message = "can have 30 letters, and no other signs") String name) {
    }

    /** What the page may know about the account it is logged in to. */
    public record Me(String name, boolean demo) {
        static Me of(Account account) {
            return new Me(account.getName(), account.isDemo());
        }
    }

    private final Accounts accounts;
    private final Sessions sessions;
    private final UsageLimits limits;

    public LoginController(Accounts accounts, Sessions sessions, UsageLimits limits) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.limits = limits;
    }

    @PostMapping("/demo")
    public ResponseEntity<Me> demo(@Valid @RequestBody DemoLogin login, HttpServletRequest http) {
        limits.checkDemo(http.getRemoteAddr());
        return welcome(accounts.openDemo(login.name()), http);
    }

    @PostMapping
    public ResponseEntity<Me> login(@Valid @RequestBody Login login, HttpServletRequest http) {
        return welcome(accounts.open(login.email(), login.code(), login.name()), http);
    }

    @DeleteMapping
    public ResponseEntity<Void> logout(@CookieValue(name = AccountCheck.COOKIE, required = false) String token, HttpServletRequest http) {
        if (token != null) {
            sessions.close(token);
        }
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO, http)).build();
    }

    private ResponseEntity<Me> welcome(Account account, HttpServletRequest http) {
        String token = sessions.open(account.getId());
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie(token, Sessions.LIFE, http)).body(Me.of(account));
    }

    /** HttpOnly: no script can read it, not even ours. SameSite=Strict: no other site can make the browser send it. */
    private static String cookie(String token, Duration life, HttpServletRequest http) {
        return ResponseCookie.from(AccountCheck.COOKIE, token).httpOnly(true).secure(http.isSecure()).sameSite("Strict")
                .path("/").maxAge(life).build().toString();
    }
}
