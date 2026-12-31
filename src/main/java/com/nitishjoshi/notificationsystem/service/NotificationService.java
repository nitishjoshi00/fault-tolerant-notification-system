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

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Stream;

/** Accepts messages, puts dead ones back and rescues lost ones. Every change here saves the row and its outbox ticket together. */
@Service
public class NotificationService {

    /** Turned into "422 Unprocessable" for the caller. */
    public static class KeyReusedException extends RuntimeException {
        public KeyReusedException() {
            super("This Idempotency-Key was already used for a different message. Use a new key.");
        }
    }

    private static final int BATCH = 500;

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

    /**
     * The notification that this key was used for before, if it was. The request has to be the same one too:
     * answering "accepted" to a different message would drop it without a word.
     */
    public Optional<Notification> findEarlier(String key, NotificationRequest request) {
        if (key == null) {
            return Optional.empty();
        }
        Optional<Notification> earlier = notifications.findByIdempotencyKey(key);
        String before = earlier.map(Notification::getRequestHash).orElse(null); // null in rows from before V3
        if (before != null && !before.equals(hash(request))) {
            throw new KeyReusedException();
        }
        return earlier;
    }

    private record Text(String subject, String content) {
    }

    /** Throws if the message can't be sent the way it is written. Ask before counting it against a limit. */
    public void check(NotificationRequest request) {
        write(request);
    }

    private Text write(NotificationRequest request) {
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
        String problem = request.channel() == NotificationChannel.SMS ? SmsText.problem(content) : null;
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        return new Text(subject, content);
    }

    /** If two requests with the same key race, the unique column lets only one in and the other gets an exception. */
    @Transactional
    public Notification accept(NotificationRequest request, String idempotencyKey) {
        return accept(request, idempotencyKey, false);
    }

    /** @param simulated for a demo account: the message takes the whole way and stops just before the real provider */
    @Transactional
    public Notification accept(NotificationRequest request, String idempotencyKey, boolean simulated) {
        Text text = write(request);
        return save(Notification.builder()
                .recipient(request.recipient())
                .channel(request.channel())
                .subject(text.subject())
                .content(text.content())
                .idempotencyKey(idempotencyKey)
                .requestHash(idempotencyKey == null ? null : hash(request))
                .expiresAt(request.validMinutes() == null ? null : Instant.now().plus(Duration.ofMinutes(request.validMinutes())))
                .simulated(simulated));
    }

    /** The row and its ticket, always together. A mailing calls this once for each receiver, all in one transaction. */
    @Transactional
    public Notification save(Notification.NotificationBuilder message) {
        Instant now = Instant.now();
        // Flush now: the outbox row points at this one, so Postgres has to know it first.
        Notification saved = notifications.saveAndFlush(message.id(UUID.randomUUID()).status(NotificationStatus.PENDING)
                .createdAt(now).updatedAt(now).build());
        writeTicket(saved.getId(), saved.getChannel());
        return saved;
    }

    /** Puts one notification from the DLQ back into Kafka with a clean retry count. False if it isn't on the DLQ. */
    @Transactional
    public boolean requeue(UUID id) {
        if (notifications.putBack(id) == 0) {
            return false;
        }
        writeTicket(id, notifications.findById(id).orElseThrow().getChannel());
        audit.save(AuditEntry.builder().action("REQUEUED").notificationId(id).createdAt(Instant.now()).build());
        return true;
    }

    /** For the sender: tries again for the people who didn't get it, and leaves everybody else in peace. */
    @Transactional
    public int requeueMailing(UUID mailingId) {
        return (int) notifications.findDeadOfMailing(mailingId).stream().filter(this::requeue).count();
    }

    /** After an outage: puts back everything a channel lost, up to 500 at a time. */
    @Transactional
    public int requeueAll(NotificationChannel channel) {
        List<UUID> dead = notifications.findDead(channel.name(), BATCH);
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

    /** Writes a new ticket for messages that have been stuck for this long. See Rescuer. */
    @Transactional
    public int rescueStuck(int minutes) {
        List<Notification> stuck = notifications.lockStuck(minutes, BATCH);
        if (stuck.isEmpty()) {
            return 0;
        }
        for (Notification n : stuck) {
            writeTicket(n.getId(), n.getChannel());
            audit.save(AuditEntry.builder().action("RESCUED").notificationId(n.getId()).createdAt(Instant.now()).build());
        }
        // Puts them at the back of the line, so the next round doesn't write a second ticket for the same ones.
        notifications.touch(stuck.stream().map(Notification::getId).toList());
        return stuck.size();
    }

    /** Every part goes in with its length, so that no two different requests can look the same. */
    private static String hash(NotificationRequest request) {
        StringBuilder all = new StringBuilder();
        Stream.of(request.channel().name(), request.recipient(), request.subject(), request.content(), request.template())
                .forEach(part -> add(all, part));
        if (request.data() != null) {
            new TreeMap<>(request.data()).forEach((name, value) -> {
                add(all, name);
                add(all, value);
            });
        }
        if (request.validMinutes() != null) { // only then, so that the keys from before V6 still match
            add(all, "valid " + request.validMinutes());
        }
        return Fingerprint.of(all.toString());
    }

    private static void add(StringBuilder all, String part) {
        all.append(part == null ? "-" : part.length() + ":" + part);
    }

    private void writeTicket(UUID id, NotificationChannel channel) {
        outbox.save(OutboxMessage.builder().notificationId(id).topic(Topics.of(channel)).createdAt(Instant.now()).build());
    }
}
