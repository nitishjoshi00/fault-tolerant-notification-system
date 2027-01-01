package com.nitishjoshi.notificationsystem.repository;

import com.nitishjoshi.notificationsystem.model.OutboxMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface OutboxRepository extends JpaRepository<OutboxMessage, Long> {

    /** SKIP LOCKED: two copies of the app never pick up the same tickets, and never wait for each other. */
    @Query(nativeQuery = true, value = """
            select * from outbox
             where published_at is null
             order by id
             limit :max
             for update skip locked
            """)
    List<OutboxMessage> lockNextBatch(int max);

    long countByPublishedAtIsNull();

    /** In seconds, 0 if nothing is waiting. */
    @Query(nativeQuery = true, value = """
            select cast(coalesce(extract(epoch from now() - min(created_at)), 0) as double precision)
              from outbox where published_at is null
            """)
    double ageOfOldestWaiting();

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = "update outbox set published_at = now() where id in (:ids)")
    int markPublished(List<Long> ids);

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = "delete from outbox where published_at < now() - make_interval(days => :days)")
    int deletePublishedBefore(int days);
}
