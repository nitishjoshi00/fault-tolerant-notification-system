package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.dto.MailingRequest;
import com.nitishjoshi.notificationsystem.dto.MailingView;
import com.nitishjoshi.notificationsystem.model.Account;
import com.nitishjoshi.notificationsystem.model.Mailing;
import com.nitishjoshi.notificationsystem.model.Notification;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.model.Receiver;
import com.nitishjoshi.notificationsystem.model.Receiver.Answer;
import com.nitishjoshi.notificationsystem.repository.MailingRepository;
import com.nitishjoshi.notificationsystem.repository.NotificationRepository;
import com.nitishjoshi.notificationsystem.repository.ReceiverRepository;
import com.nitishjoshi.notificationsystem.service.NotificationService.KeyReusedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * One message to several people. Each of them gets a row, a ticket and retries of their own, so one wrong
 * address can't hold up or repeat anybody else's message.
 */
@Service
public class Mailings {

    private final MailingRepository mailings;
    private final ReceiverRepository receivers;
    private final NotificationRepository notifications;
    private final NotificationService service;
    private final Receivers list;
    private final UsageLimits limits;

    public Mailings(MailingRepository mailings, ReceiverRepository receivers, NotificationRepository notifications,
            NotificationService service, Receivers list, UsageLimits limits) {
        this.mailings = mailings;
        this.receivers = receivers;
        this.notifications = notifications;
        this.service = service;
        this.list = list;
        this.limits = limits;
    }

    /** The mailing that this account used the key for before. Somebody else may have the same key, that is another mailing. */
    public Optional<Mailing> findEarlier(Account account, String key, MailingRequest request) {
        Optional<Mailing> earlier = mailings.findByAccountIdAndRequestKey(account.getId(), key);
        if (earlier.isPresent() && !earlier.get().getRequestHash().equals(hash(request))) {
            throw new KeyReusedException();
        }
        return earlier;
    }

    /** All or nothing: the mailing, a row for each person and a ticket for each row are saved in one transaction. */
    @Transactional
    public Mailing send(Account account, String key, MailingRequest request) {
        List<Receiver> to = receivers.findByAccountIdAndIdIn(account.getId(), request.receivers());
        if (to.size() != request.receivers().size()) {
            throw new IllegalArgumentException("One of these receivers isn't on your list");
        }
        for (Receiver r : to) {
            if (r.getAnswer() != Answer.YES || r.isRemoved()) {
                throw new IllegalArgumentException(r.getName() + " hasn't said yes");
            }
            String problem = r.getChannel() == NotificationChannel.SMS ? SmsText.problem(contentFor(r, account, request)) : null;
            if (problem != null) {
                throw new IllegalArgumentException(problem + ", with the stop link");
            }
        }
        limits.checkAccount(account.getId(), to.size());
        if (!account.isDemo()) {
            // If a later one is refused, the earlier ones have been counted for nothing. That errs on the safe side.
            to.forEach(r -> limits.check(r.getChannel(), r.getAddress()));
        }
        Mailing saved = mailings.saveAndFlush(Mailing.builder().id(UUID.randomUUID()).accountId(account.getId())
                .subject(request.subject()).content(request.content()).requestKey(key).requestHash(hash(request))
                .createdAt(Instant.now()).build());
        for (Receiver r : to) {
            service.save(Notification.builder().mailingId(saved.getId()).receiverId(r.getId())
                    .recipient(r.getAddress()).channel(r.getChannel())
                    .subject(subjectFor(account, request)).content(contentFor(r, account, request))
                    .simulated(account.isDemo()));
        }
        return saved;
    }

    /** The newest first. */
    public List<MailingView> of(Account account) {
        return views(account, mailings.findTop20ByAccountIdOrderByCreatedAtDesc(account.getId()));
    }

    public MailingView view(Account account, Mailing mailing) {
        return views(account, List.of(mailing)).getFirst();
    }

    /** Returns how many go out again. */
    public int retryFailed(Account account, UUID id) {
        Mailing mailing = mailings.findByIdAndAccountId(id, account.getId())
                .orElseThrow(() -> new NotThereException("You have no message like that"));
        return service.requeueMailing(mailing.getId());
    }

    private List<MailingView> views(Account account, List<Mailing> some) {
        Map<UUID, List<Notification>> messages = notifications.findByMailingIdInOrderByCreatedAtAscIdAsc(some.stream().map(Mailing::getId).toList())
                .stream().collect(Collectors.groupingBy(Notification::getMailingId));
        List<UUID> people = messages.values().stream().flatMap(List::stream).map(Notification::getReceiverId).distinct().toList();
        Map<UUID, Receiver> byId = receivers.findByAccountIdAndIdIn(account.getId(), people).stream()
                .collect(Collectors.toMap(Receiver::getId, Function.identity()));
        return some.stream().map(m -> MailingView.of(m, messages.getOrDefault(m.getId(), List.of()), byId)).toList();
    }

    private static String subjectFor(Account account, MailingRequest request) {
        return request.subject() == null || request.subject().isBlank() ? "A message from " + account.getName() : request.subject();
    }

    /** Every email and text says who it is from and how to stop it. With push the browser has its own switch for that. */
    private String contentFor(Receiver r, Account account, MailingRequest request) {
        return switch (r.getChannel()) {
            case EMAIL -> request.content() + "\n\nSent by " + account.getName() + ". Stop these messages: " + list.link(r);
            case SMS -> request.content() + "\nStop: " + list.link(r);
            case PUSH -> request.content();
        };
    }

    private static String hash(MailingRequest request) {
        StringBuilder all = new StringBuilder();
        new TreeSet<>(request.receivers()).forEach(all::append);
        String subject = request.subject() == null ? "" : request.subject();
        return Fingerprint.of(all + ":" + subject.length() + ":" + subject + request.content());
    }
}
