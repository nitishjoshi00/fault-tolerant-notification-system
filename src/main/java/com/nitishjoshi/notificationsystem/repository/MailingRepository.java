package com.nitishjoshi.notificationsystem.repository;

import com.nitishjoshi.notificationsystem.model.Mailing;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MailingRepository extends JpaRepository<Mailing, UUID> {

    Optional<Mailing> findByAccountIdAndRequestKey(UUID accountId, String requestKey);

    Optional<Mailing> findByIdAndAccountId(UUID id, UUID accountId);

    List<Mailing> findTop20ByAccountIdOrderByCreatedAtDesc(UUID accountId);

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            delete from mailings where created_at < now() - make_interval(days => :days)
            """)
    int deleteOlderThan(int days);
}
