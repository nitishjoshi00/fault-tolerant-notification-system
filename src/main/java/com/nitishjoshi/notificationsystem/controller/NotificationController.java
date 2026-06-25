package com.nitishjoshi.notificationsystem.controller;

import com.nitishjoshi.notificationsystem.dto.NotificationRequest;
import com.nitishjoshi.notificationsystem.kafka.NotificationProducer;
import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationStatus;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/notifications")
public class NotificationController {

    private final NotificationRepository notificationRepository;
    private final NotificationProducer notificationProducer;

    public NotificationController(NotificationRepository notificationRepository,
            NotificationProducer notificationProducer) {
        this.notificationRepository = notificationRepository;
        this.notificationProducer = notificationProducer;
    }

    @PostMapping
    public ResponseEntity<Long> createNotification(@RequestBody NotificationRequest request) {
        Notification notification = Notification.builder()
                .recipient(request.recipient())
                .channel(request.channel())
                .content(request.content())
                .status(NotificationStatus.PENDING)
                .retryCount(0)
                .createdAt(LocalDateTime.now())
                .build();

        Notification saved = notificationRepository.save(notification);

        notificationProducer.send(saved.getId());

        return ResponseEntity.status(HttpStatus.ACCEPTED).body(saved.getId());
    }
}