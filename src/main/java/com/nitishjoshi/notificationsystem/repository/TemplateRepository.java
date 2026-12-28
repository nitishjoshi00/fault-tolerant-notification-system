package com.nitishjoshi.notificationsystem.repository;

import com.nitishjoshi.notificationsystem.model.Template;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TemplateRepository extends JpaRepository<Template, String> {
}
