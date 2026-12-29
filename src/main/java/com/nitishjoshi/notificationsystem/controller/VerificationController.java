package com.nitishjoshi.notificationsystem.controller;

import com.nitishjoshi.notificationsystem.dto.VerificationRequest;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.service.Bounces;
import com.nitishjoshi.notificationsystem.service.RecipientRules;
import com.nitishjoshi.notificationsystem.service.UsageLimits;
import com.nitishjoshi.notificationsystem.service.Verifications;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/verifications")
public class VerificationController {

    private final Verifications verifications;
    private final RecipientRules recipientRules;
    private final UsageLimits usageLimits;
    private final Bounces bounces;

    public VerificationController(Verifications verifications, RecipientRules recipientRules, UsageLimits usageLimits,
            Bounces bounces) {
        this.verifications = verifications;
        this.recipientRules = recipientRules;
        this.usageLimits = usageLimits;
        this.bounces = bounces;
    }

    @PostMapping
    public ResponseEntity<Void> start(@Valid @RequestBody VerificationRequest request, HttpServletRequest http) {
        if (request.channel() == NotificationChannel.PUSH) {
            throw new IllegalArgumentException("Push needs no code");
        }
        String problem = recipientRules.problem(request.channel(), request.recipient());
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        bounces.check(request.channel(), request.recipient());
        usageLimits.checkVisitor(http.getRemoteAddr());
        usageLimits.check(request.channel(), request.recipient());
        verifications.start(request.channel(), request.recipient());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/confirm")
    public Map<String, String> confirm(@Valid @RequestBody VerificationRequest request) {
        if (request.code() == null) {
            throw new IllegalArgumentException("The code is missing");
        }
        return Map.of("token", verifications.confirm(request.channel(), request.recipient(), request.code()));
    }
}
