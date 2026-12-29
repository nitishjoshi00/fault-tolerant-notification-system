package com.nitishjoshi.notificationsystem.repository;

import com.nitishjoshi.notificationsystem.model.Account;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    Optional<Account> findByEmail(String email);

    /** Their receivers and messages go with them, see "on delete cascade" in the tables. */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query(nativeQuery = true, value = """
            delete from accounts where demo and created_at < now() - make_interval(days => :days)
            """)
    int deleteDemosOlderThan(int days);
}
