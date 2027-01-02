package com.nitishjoshi.notificationsystem.repository;

import com.nitishjoshi.notificationsystem.model.Notification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Status changes are single UPDATE statements with the old status in the WHERE clause.
 * Postgres lets only one of two racing updates match, so the row itself is the lock.
 */
public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    Optional<Notification> findByIdempotencyKey(String idempotencyKey);

    /**
     * Returns 1 if this consumer may send the notification, 0 if it is finished or somebody else has it.
     *
     * @param claim a new id for every try, so that markFailed can tell whose claim it gives back
     */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            update notifications
               set status = 'PROCESSING',
                   claimed_by = :claim,
                   locked_until = now() + make_interval(secs => :claimSeconds),
                   updated_at = now()
             where id = :id
               and (status in ('PENDING', 'RETRYING')
                    or (status = 'PROCESSING' and locked_until < now()))
               and (expires_at is null or expires_at > now())
            """)
    int claim(UUID id, UUID claim, int claimSeconds);

    /** Returns 1 if this call found the message too late to be of use. Whoever is sending it right now may finish. */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            update notifications
               set status = 'EXPIRED', locked_until = null, updated_at = now()
             where id = :id and expires_at <= now()
               and (status in ('PENDING', 'RETRYING')
                    or (status = 'PROCESSING' and locked_until < now()))
            """)
    int markExpired(UUID id);

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            update notifications
               set status = 'SENT', provider_message_id = :receipt, last_error = null,
                   locked_until = null, sent_at = now(), updated_at = now()
             where id = :id
            """)
    int markSent(UUID id, String receipt);

    /**
     * Always counts the try, but gives back only its own claim. A consumer that hung for longer than its claim lasts
     * may report its failure while the next one is already sending, and must not open the door for a third.
     * If a duplicate has moved the row to the DLQ in the meantime, it stays there.
     */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            update notifications
               set status = case when status = 'PROCESSING' and claimed_by = :claim then 'RETRYING' else status end,
                   locked_until = case when claimed_by = :claim then null else locked_until end,
                   retry_count = retry_count + 1, last_error = :error, updated_at = now()
             where id = :id and status not in ('SENT', 'BOUNCED')
            """)
    int markFailed(UUID id, UUID claim, String error);

    /** SENT stays SENT: a late duplicate on the DLQ must not hide a message that arrived. The same goes for EXPIRED. */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            update notifications
               set status = 'DLQ', locked_until = null, updated_at = now()
             where id = :id and status not in ('SENT', 'BOUNCED', 'EXPIRED', 'DLQ')
            """)
    int markDead(UUID id);

    /** The company that took the message says that it never arrived. Only they know which one, by their own id for it. */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            update notifications
               set status = 'BOUNCED', last_error = :reason, updated_at = now()
             where provider_message_id = :receipt and status = 'SENT'
            """)
    int markBounced(String receipt, String reason);

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            update notifications
               set status = 'PENDING', retry_count = 0, last_error = null, updated_at = now()
             where id = :id and status = 'DLQ'
            """)
    int putBack(UUID id);

    @Query(nativeQuery = true, value = """
            select id from notifications
             where channel = :channel and status = 'DLQ'
             order by created_at limit :max
            """)
    List<UUID> findDead(String channel, int max);

    /** Always in the same order. Without one PostgreSQL may answer differently after every update. */
    List<Notification> findByMailingIdInOrderByCreatedAtAscIdAsc(Collection<UUID> mailingIds);

    /** What went wrong in one mailing and may still go out. Whoever said stop in the meantime is left alone. */
    @Query(nativeQuery = true, value = """
            select n.id from notifications n join receivers r on r.id = n.receiver_id
             where n.mailing_id = :mailingId and n.status = 'DLQ' and r.answer = 'YES' and not r.removed
            """)
    List<UUID> findDeadOfMailing(UUID mailingId);

    /**
     * Unfinished, untouched for a while, and with no ticket waiting in the outbox. A long line at a slow provider
     * looks the same, which does no harm: the extra ticket finds the message already sent and is dropped.
     */
    @Query(nativeQuery = true, value = """
            select * from notifications n
             where status in ('PENDING', 'PROCESSING', 'RETRYING')
               and updated_at < now() - make_interval(mins => :minutes)
               and not exists (select 1 from outbox o where o.notification_id = n.id and o.published_at is null)
             order by updated_at limit :max
               for update of n skip locked
            """)
    List<Notification> lockStuck(int minutes, int max);

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = "update notifications set updated_at = now() where id in (:ids)")
    int touch(List<UUID> ids);

    @Query(nativeQuery = true, value = "select * from notifications order by created_at desc limit :max")
    List<Notification> findNewest(int max);

    /** The outbox and the log of tries go with it, see "on delete cascade" in the tables. */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            delete from notifications where created_at < now() - make_interval(days => :days)
            """)
    int deleteOlderThan(int days);

    interface StatusCount {
        String getChannel();

        String getStatus();

        long getTotal();
    }

    @Query(nativeQuery = true, value = """
            select channel, status, count(*) as total from notifications group by channel, status
            """)
    List<StatusCount> countByChannelAndStatus();
}
