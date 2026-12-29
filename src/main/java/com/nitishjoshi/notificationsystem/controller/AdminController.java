package com.nitishjoshi.notificationsystem.controller;

import com.nitishjoshi.notificationsystem.model.AuditEntry;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.repository.AuditRepository;
import com.nitishjoshi.notificationsystem.service.ChannelSwitches;
import com.nitishjoshi.notificationsystem.service.NotificationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** For the dashboard, admin.html. AdminKeyCheck checks the key before any call gets here. */
@RestController
@RequestMapping("/admin")
public class AdminController {

    public record SwitchRequest(boolean up) {
    }

    private final NotificationService service;
    private final ChannelSwitches switches;
    private final AuditRepository audit;

    public AdminController(NotificationService service, ChannelSwitches switches, AuditRepository audit) {
        this.service = service;
        this.switches = switches;
        this.audit = audit;
    }

    @PostMapping("/notifications/{id}/requeue")
    public ResponseEntity<Void> requeue(@PathVariable UUID id) {
        return service.requeue(id) ? ResponseEntity.accepted().build() : ResponseEntity.notFound().build();
    }

    @PostMapping("/channels/{channel}/requeue")
    public Map<String, Integer> requeueAll(@PathVariable NotificationChannel channel) {
        return Map.of("requeued", service.requeueAll(channel));
    }

    @PutMapping("/channels/{channel}")
    public ResponseEntity<Void> flip(@PathVariable NotificationChannel channel, @RequestBody SwitchRequest request) {
        switches.set(channel, request.up());
        audit.save(AuditEntry.builder().action(request.up() ? "SWITCHED_ON" : "SWITCHED_OFF").detail(channel.name())
                .createdAt(Instant.now()).build());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/audit")
    public List<AuditEntry> audit() {
        return audit.findTop50ByOrderByIdDesc();
    }
}
