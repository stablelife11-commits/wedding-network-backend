package com.wedding.weddingnetwork.repository;

import com.wedding.weddingnetwork.entity.Event;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface EventRepository extends JpaRepository<Event, Long> {
    Optional<Event> findByEventIdAndDeletedAtIsNull(Long eventId);
    Page<Event> findByDeletedAtIsNull(Pageable pageable);
    boolean existsByEventIdAndDeletedAtIsNull(Long eventId);

    @Query("""
        SELECT e FROM Event e
        WHERE e.deletedAt IS NULL
          AND (
              e.hostPersonId = :personId
              OR (:hubId IS NOT NULL AND e.hostHubId = :hubId)
              OR EXISTS (SELECT 1 FROM Invitation i WHERE i.eventId = e.eventId AND i.personId = :personId)
          )
        ORDER BY e.eventDate DESC
        """)
    Page<Event> findMyEvents(@Param("personId") Long personId, @Param("hubId") Long hubId, Pageable pageable);
}
