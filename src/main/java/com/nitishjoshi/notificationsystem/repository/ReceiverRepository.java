package com.nitishjoshi.notificationsystem.repository;

import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.model.Receiver;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Everything a logged-in person asks for goes by their account id too, so a guessed id finds nothing. */
public interface ReceiverRepository extends JpaRepository<Receiver, UUID> {

    List<Receiver> findByAccountIdAndRemovedFalseOrderByCreatedAt(UUID accountId);

    List<Receiver> findByAccountIdAndIdIn(UUID accountId, Collection<UUID> ids);

    Optional<Receiver> findByAccountIdAndChannelAndAddress(UUID accountId, NotificationChannel channel, String address);

    Optional<Receiver> findByInvite(String invite);

    long countByAccountId(UUID accountId);

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            update receivers set removed = :removed where id = :id and account_id = :accountId and removed <> :removed
            """)
    int setRemoved(UUID id, UUID accountId, boolean removed);

    /** Push has no address until now: it is the subscription that the browser hands over with the YES. */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            update receivers set answer = :answer, address = coalesce(cast(:address as varchar), address) where id = :id
            """)
    int setAnswer(UUID id, String answer, String address);

    /** On every list that has this address, whoever wrote the message that came back. */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            update receivers set answer = 'BOUNCED' where channel = :channel and address = :address
            """)
    int markBounced(String channel, String address);

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            delete from receivers where answer = 'INVITED' and created_at < now() - make_interval(days => :days)
            """)
    int deleteUnanswered(int days);
}
