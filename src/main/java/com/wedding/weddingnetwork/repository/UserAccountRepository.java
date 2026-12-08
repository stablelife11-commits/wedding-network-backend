package com.wedding.weddingnetwork.repository;

import com.wedding.weddingnetwork.entity.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {
    Optional<UserAccount> findByPhoneE164(String phoneE164);
    Optional<UserAccount> findByPersonId(Long personId);
    boolean existsByPhoneE164(String phoneE164);
}

