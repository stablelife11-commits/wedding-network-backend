package com.wedding.weddingnetwork.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "events")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Event {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long eventId;

    @Column(nullable = false, length = 200)
    private String eventTitle;

    @Column(nullable = false)
    private LocalDateTime eventDate;

    private Long venueLocationId;

    @Column(length = 255)
    private String venueStreetAddress;

    private Long hostPersonId;
    private Long hostHubId;
    private Long bridePersonId;
    private Long groomPersonId;

    @Column(length = 500)
    private String cardTemplateUrl;

    @Builder.Default
    @Column(nullable = false, length = 20)
    private String privacyLevel = "INVITE_ONLY"; // PUBLIC, FAMILY_NETWORK, INVITE_ONLY

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    private LocalDateTime deletedAt;

    @PrePersist
    public void prePersist() {
        LocalDateTime now = LocalDateTime.now();
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        if (this.updatedAt == null) {
            this.updatedAt = now;
        }
        if (this.privacyLevel == null) {
            this.privacyLevel = "INVITE_ONLY";
        }
    }

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
