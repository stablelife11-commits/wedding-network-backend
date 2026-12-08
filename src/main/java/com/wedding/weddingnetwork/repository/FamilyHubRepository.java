package com.wedding.weddingnetwork.repository;

import com.wedding.weddingnetwork.entity.FamilyHub;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface FamilyHubRepository extends JpaRepository<FamilyHub, Long> {
    Optional<FamilyHub> findByHubIdAndDeletedAtIsNull(Long hubId);
    Page<FamilyHub> findByDeletedAtIsNull(Pageable pageable);
    boolean existsByHubIdAndDeletedAtIsNull(Long hubId);
}
