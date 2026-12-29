package com.nitishjoshi.notificationsystem.controller;

import com.nitishjoshi.notificationsystem.dto.NotificationRequest;
import com.nitishjoshi.notificationsystem.dto.NotificationView;
import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.repository.DeliveryAttemptRepository;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import com.nitishjoshi.notificationsystem.service.Bounces;
import com.nitishjoshi.notificationsystem.service.NotificationService;
import com.nitishjoshi.notificationsystem.service.RecipientRules;
import com.nitishjoshi.notificationsystem.service.UsageLimits;
import com.nitishjoshi.notificationsystem.service.Verifications;
import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@RestController
@RequestMapping("/notifications")
public class NotificationController {

    private final NotificationService service;
    private final NotificationRepository notifications;
    private final DeliveryAttemptRepository attempts;
    private final RecipientRules recipientRules;
    private final UsageLimits usageLimits;
    private final Verifications verifications;
    private final Bounces bounces;

    public NotificationController(NotificationService service, NotificationRepository notifications,
            DeliveryAttemptRepository attempts, RecipientRules recipientRules, UsageLimits usageLimits,
            Verifications verifications, Bounces bounces) {
        this.service = service;
        this.notifications = notifications;
        this.attempts = attempts;
        this.recipientRules = recipientRules;
        this.usageLimits = usageLimits;
        this.verifications = verifications;
        this.bounces = bounces;
    }

    /** 202 Accepted: "we have it", not "it has arrived". */
    @PostMapping
    public ResponseEntity<NotificationView> create(@Valid @RequestBody NotificationRequest request,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @RequestHeader(name = "X-Recipient-Token", required = false) String token) {
        if (key != null && (key.isBlank() || key.length() > 80)) {
            throw new IllegalArgumentException("The Idempotency-Key must have 1 to 80 characters");
        }
        Optional<Notification> earlier = service.findEarlier(key, request);
        if (earlier.isPresent()) {
            return accepted(earlier.get());
        }
        String problem = recipientRules.problem(request.channel(), request.recipient());
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        bounces.check(request.channel(), request.recipient());
        service.check(request);
        verifications.require(request.channel(), request.recipient(), token);
        usageLimits.check(request.channel(), request.recipient());
        try {
            return accepted(service.accept(request, key));
        } catch (DataIntegrityViolationException e) {
            // The same key arrived twice at the same moment and the other one won. Answer with that one.
            return accepted(service.findEarlier(key, request).orElseThrow(() -> e));
        }
    }

    /** Several at once, so a page can follow all of its own messages with one call. */
    @GetMapping
    public List<NotificationView> several(@RequestParam List<UUID> ids) {
        if (ids.size() > 30) {
            throw new IllegalArgumentException("Ask for 30 at most");
        }
        return notifications.findAllById(ids).stream().filter(NotificationController::isPublic)
                .map(n -> NotificationView.of(n, attempts.findByNotificationIdOrderById(n.getId()))).toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<NotificationView> get(@PathVariable UUID id) {
        return notifications.findById(id).filter(NotificationController::isPublic)
                .map(n -> ResponseEntity.ok(NotificationView.of(n, attempts.findByNotificationIdOrderById(id))))
                .orElse(ResponseEntity.notFound().build());
    }

    /** What an account sent is only shown to that account, under /my/messages. */
    private static boolean isPublic(Notification n) {
        return n.getMailingId() == null;
    }

    private static ResponseEntity<NotificationView> accepted(Notification n) {
        return ResponseEntity.accepted().body(NotificationView.of(n, List.of()));
    }
}
