package com.nitishjoshi.notificationsystem.repository;

import com.nitishjoshi.notificationsystem.model.BouncedAddress;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BouncedAddressRepository extends JpaRepository<BouncedAddress, String> {
}
