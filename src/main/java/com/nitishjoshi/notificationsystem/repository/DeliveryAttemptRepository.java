package com.nitishjoshi.notificationsystem.repository;

import com.nitishjoshi.notificationsystem.model.DeliveryAttempt;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DeliveryAttemptRepository extends JpaRepository<DeliveryAttempt, Long> {

    List<DeliveryAttempt> findByNotificationIdOrderById(UUID notificationId);
}
