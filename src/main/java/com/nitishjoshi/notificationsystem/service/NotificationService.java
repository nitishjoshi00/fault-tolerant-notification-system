package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.dto.NotificationRequest;
import com.nitishjoshi.notificationsystem.kafka.Topics;
import com.nitishjoshi.notificationsystem.model.AuditEntry;
import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.model.NotificationStatus;
import com.nitishjoshi.notificationsystem.model.OutboxMessage;
import com.nitishjoshi.notificationsystem.model.Template;
import com.nitishjoshi.notificationsystem.repository.AuditRepository;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import com.nitishjoshi.notificationsystem.repository.OutboxRepository;
import com.nitishjoshi.notificationsystem.repository.TemplateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Takes orders and puts dead ones back. Every change here saves the row and its outbox ticket together. */
@Service
public class NotificationService {

    private static final int REQUEUE_BATCH = 500;

    private final NotificationRepository notifications;
    private final OutboxRepository outbox;
    private final TemplateRepository templates;
    private final AuditRepository audit;

    public NotificationService(NotificationRepository notifications, OutboxRepository outbox,
            TemplateRepository templates, AuditRepository audit) {
        this.notifications = notifications;
        this.outbox = outbox;
        this.templates = templates;
        this.audit = audit;
    }

    public Optional<Notification> findByIdempotencyKey(String key) {
        return key == null ? Optional.empty() : notifications.findByIdempotencyKey(key);
    }

    /** If two requests with the same key race, the unique column lets only one in and the other gets an exception. */
    @Transactional
    public Notification accept(NotificationRequest request, String idempotencyKey) {
        String subject = request.subject();
        String content = request.content();
        if (request.template() != null) {
            Template template = templates.findById(request.template())
                    .orElseThrow(() -> new IllegalArgumentException("There is no template called " + request.template()));
            Map<String, String> data = request.data() == null ? Map.of() : request.data();
            subject = TemplateRenderer.render(template.getSubject(), data);
            content = TemplateRenderer.render(template.getBody(), data);
            if (content.length() > 1000 || (subject != null && subject.length() > 200)) {
                throw new IllegalArgumentException("The filled-in template is too long");
            }
        }
        Instant now = Instant.now();
        // Flush now: the outbox row points at this one, so Postgres has to know it first.
        Notification saved = notifications.saveAndFlush(Notification.builder()
                .id(UUID.randomUUID())
                .recipient(request.recipient())
                .channel(request.channel())
                .subject(subject)
                .content(content)
                .status(NotificationStatus.PENDING)
                .idempotencyKey(idempotencyKey)
                .createdAt(now)
                .updatedAt(now)
                .build());
        writeTicket(saved.getId(), saved.getChannel());
        return saved;
    }

    /** Puts one notification from the DLQ back on the rail with a clean retry count. False if it isn't on the DLQ. */
    @Transactional
    public boolean requeue(UUID id) {
        if (notifications.putBack(id) == 0) {
            return false;
        }
        writeTicket(id, notifications.findById(id).orElseThrow().getChannel());
        audit.save(AuditEntry.builder().action("REQUEUED").notificationId(id).createdAt(Instant.now()).build());
        return true;
    }

    /** After an outage: puts back everything a channel lost, up to 500 at a time. */
    @Transactional
    public int requeueAll(NotificationChannel channel) {
        List<UUID> dead = notifications.findDead(channel.name(), REQUEUE_BATCH);
        int count = 0;
        for (UUID id : dead) {
            if (notifications.putBack(id) == 1) {
                writeTicket(id, channel);
                count++;
            }
        }
        audit.save(AuditEntry.builder().action("REQUEUED_ALL").detail(channel + ": " + count)
                .createdAt(Instant.now()).build());
        return count;
    }

    private void writeTicket(UUID id, NotificationChannel channel) {
        outbox.save(OutboxMessage.builder().notificationId(id).topic(Topics.of(channel)).createdAt(Instant.now()).build());
    }
}
