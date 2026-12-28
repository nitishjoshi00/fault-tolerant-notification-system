package com.nitishjoshi.notificationsystem.controller;

import com.nitishjoshi.notificationsystem.dto.NotificationRequest;
import com.nitishjoshi.notificationsystem.dto.NotificationView;
import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.repository.DeliveryAttemptRepository;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import com.nitishjoshi.notificationsystem.service.NotificationService;
import com.nitishjoshi.notificationsystem.service.RecipientRules;
import com.nitishjoshi.notificationsystem.service.UsageLimits;
import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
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

    public NotificationController(NotificationService service, NotificationRepository notifications,
            DeliveryAttemptRepository attempts, RecipientRules recipientRules, UsageLimits usageLimits) {
        this.service = service;
        this.notifications = notifications;
        this.attempts = attempts;
        this.recipientRules = recipientRules;
        this.usageLimits = usageLimits;
    }

    /** 202 Accepted: "we have it", not "it has arrived". */
    @PostMapping
    public ResponseEntity<NotificationView> create(@Valid @RequestBody NotificationRequest request,
            @RequestHeader(name = "Idempotency-Key", required = false) String key) {
        if (key != null && (key.isBlank() || key.length() > 80)) {
            throw new IllegalArgumentException("The Idempotency-Key must have 1 to 80 characters");
        }
        Optional<Notification> earlier = service.findByIdempotencyKey(key);
        if (earlier.isPresent()) {
            return accepted(earlier.get());
        }
        String problem = recipientRules.problem(request.channel(), request.recipient());
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        usageLimits.check(request.channel(), request.recipient());
        try {
            return accepted(service.accept(request, key));
        } catch (DataIntegrityViolationException e) {
            // The same request arrived twice at the same moment and the other one won. Answer with that one.
            return accepted(service.findByIdempotencyKey(key).orElseThrow(() -> e));
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<NotificationView> get(@PathVariable UUID id) {
        return notifications.findById(id)
                .map(n -> ResponseEntity.ok(NotificationView.of(n, attempts.findByNotificationIdOrderById(id))))
                .orElse(ResponseEntity.notFound().build());
    }

    private static ResponseEntity<NotificationView> accepted(Notification n) {
        return ResponseEntity.accepted().body(NotificationView.of(n, List.of()));
    }
}
