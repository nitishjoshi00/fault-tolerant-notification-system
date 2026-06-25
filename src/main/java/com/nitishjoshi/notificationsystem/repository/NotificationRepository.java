package com.nitishjoshi.notificationsystem.repository;

import com.nitishjoshi.notificationsystem.model.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
}