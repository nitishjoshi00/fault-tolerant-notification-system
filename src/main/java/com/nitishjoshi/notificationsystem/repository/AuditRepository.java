package com.nitishjoshi.notificationsystem.repository;

import com.nitishjoshi.notificationsystem.model.AuditEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface AuditRepository extends JpaRepository<AuditEntry, Long> {

    List<AuditEntry> findTop50ByOrderByIdDesc();

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = "delete from audit_log where created_at < now() - make_interval(days => :days)")
    int deleteOlderThan(int days);
}
