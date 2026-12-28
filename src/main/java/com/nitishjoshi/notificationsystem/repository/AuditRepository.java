package com.nitishjoshi.notificationsystem.repository;

import com.nitishjoshi.notificationsystem.model.AuditEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditRepository extends JpaRepository<AuditEntry, Long> {

    List<AuditEntry> findTop50ByOrderByIdDesc();
}
