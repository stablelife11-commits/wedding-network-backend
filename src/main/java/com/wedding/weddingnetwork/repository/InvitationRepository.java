package com.wedding.weddingnetwork.repository;

import com.wedding.weddingnetwork.entity.Invitation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface InvitationRepository extends JpaRepository<Invitation, Long> {

    Page<Invitation> findByEventId(Long eventId, Pageable pageable);

    Optional<Invitation> findByRsvpToken(String rsvpToken);

    Optional<Invitation> findByProviderMessageId(String providerMessageId);

    @Query("""
        SELECT COUNT(p) FROM Person p
        LEFT JOIN Location l ON l.locationId = CASE
            WHEN :addressScope = 'NATIVE' THEN p.nativeLocationId
            ELSE COALESCE(p.currentLocationId, p.nativeLocationId)
        END
        WHERE p.deletedAt IS NULL
          AND (:hubId IS NULL OR p.hubId = :hubId)
          AND (:district IS NULL OR :district = '' OR LOWER(l.district) = LOWER(:district))
        """)
    long countEligibleTargetPool(
            @Param("hubId") Long hubId,
            @Param("district") String district,
            @Param("addressScope") String addressScope
    );

    @Modifying
    @Transactional
    @Query(value = """
        INSERT IGNORE INTO invitations (
            event_id, person_id, channel, delivery_status, retry_count, rsvp_status, guest_count, rsvp_token, created_at, updated_at
        )
        SELECT
            :eventId,
            p.person_id,
            'WHATSAPP',
            'QUEUED',
            0,
            'PENDING',
            1,
            UUID(),
            NOW(),
            NOW()
        FROM persons p
        LEFT JOIN locations l ON l.location_id = CASE
            WHEN :addressScope = 'NATIVE' THEN p.native_location_id
            ELSE COALESCE(p.current_location_id, p.native_location_id)
        END
        WHERE p.deleted_at IS NULL
          AND p.phone_number IS NOT NULL
          AND TRIM(p.phone_number) <> ''
          AND p.whatsapp_opt_in = 1
          AND (:hubId IS NULL OR p.hub_id = :hubId)
          AND (:district IS NULL OR :district = '' OR l.district = :district)
          AND NOT EXISTS (
              SELECT 1 FROM invitations i WHERE i.event_id = :eventId AND i.person_id = p.person_id
          )
        """, nativeQuery = true)
    int bulkEnqueueForEvent(
            @Param("eventId") Long eventId,
            @Param("hubId") Long hubId,
            @Param("district") String district,
            @Param("addressScope") String addressScope
    );

    @Query(value = """
        SELECT * FROM invitations
        WHERE delivery_status = 'QUEUED'
          AND (next_retry_at IS NULL OR next_retry_at <= NOW())
        ORDER BY invitation_id ASC
        LIMIT :limit
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<Invitation> claimNextBatchMysql(@Param("limit") int limit);

    @Query("""
        SELECT i FROM Invitation i
        WHERE i.deliveryStatus = 'QUEUED'
          AND (i.nextRetryAt IS NULL OR i.nextRetryAt <= :now)
        ORDER BY i.invitationId ASC
        """)
    List<Invitation> findNextQueuedBatchFallback(@Param("now") LocalDateTime now, Pageable pageable);

    @Modifying
    @Query("UPDATE Invitation i SET i.deliveryStatus = 'PROCESSING', i.updatedAt = :now WHERE i.invitationId IN :ids")
    int markBatchProcessing(@Param("ids") Collection<Long> ids, @Param("now") LocalDateTime now);

    @Query(value = """
        SELECT
            COUNT(*) AS totalInvitations,
            COALESCE(SUM(CASE WHEN delivery_status = 'QUEUED' THEN 1 ELSE 0 END), 0) AS queued,
            COALESCE(SUM(CASE WHEN delivery_status = 'PROCESSING' THEN 1 ELSE 0 END), 0) AS processing,
            COALESCE(SUM(CASE WHEN delivery_status = 'SENT' THEN 1 ELSE 0 END), 0) AS sent,
            COALESCE(SUM(CASE WHEN delivery_status = 'DELIVERED' THEN 1 ELSE 0 END), 0) AS delivered,
            COALESCE(SUM(CASE WHEN delivery_status = 'FAILED' THEN 1 ELSE 0 END), 0) AS failed,
            COALESCE(SUM(CASE WHEN rsvp_status = 'COMING' THEN guest_count ELSE 0 END), 0) AS confirmedGuests,
            COALESCE(SUM(CASE WHEN rsvp_status = 'NOT_COMING' THEN 1 ELSE 0 END), 0) AS declinedGuests,
            COALESCE(SUM(CASE WHEN rsvp_status = 'MAYBE' THEN 1 ELSE 0 END), 0) AS maybeGuests,
            COALESCE(SUM(CASE WHEN rsvp_status = 'PENDING' THEN 1 ELSE 0 END), 0) AS pendingRsvp
        FROM invitations
        WHERE event_id = :eventId
        """, nativeQuery = true)
    EventInvitationStats getEventInvitationStats(@Param("eventId") Long eventId);

    interface EventInvitationStats {
        Long getTotalInvitations();
        Long getQueued();
        Long getProcessing();
        Long getSent();
        Long getDelivered();
        Long getFailed();
        Long getConfirmedGuests();
        Long getDeclinedGuests();
        Long getMaybeGuests();
        Long getPendingRsvp();
    }
}
