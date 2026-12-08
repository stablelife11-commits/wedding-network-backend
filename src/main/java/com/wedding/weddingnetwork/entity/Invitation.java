package com.wedding.weddingnetwork.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "invitations")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Invitation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long invitationId;

    @Column(nullable = false)
    private Long eventId;

    @Column(nullable = false)
    private Long personId;

    @Builder.Default
    @Column(nullable = false, length = 20)
    private String channel = "WHATSAPP";

    @Column(length = 500)
    private String personalizedCardUrl;

    @Builder.Default
    @Column(nullable = false, length = 20)
    private String deliveryStatus = "QUEUED"; // QUEUED, PROCESSING, SENT, DELIVERED, FAILED

    @Builder.Default
    @Column(nullable = false)
    private Integer retryCount = 0;

    private LocalDateTime nextRetryAt;

    @Column(length = 128)
    private String providerMessageId;

    @Builder.Default
    @Column(nullable = false, length = 20)
    private String rsvpStatus = "PENDING"; // PENDING, COMING, NOT_COMING, MAYBE

    @Builder.Default
    @Column(nullable = false)
    private Integer guestCount = 1;

    @Column(nullable = false, length = 64, unique = true)
    private String rsvpToken;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    public void prePersist() {
        LocalDateTime now = LocalDateTime.now();
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        if (this.updatedAt == null) {
            this.updatedAt = now;
        }
        if (this.channel == null) {
            this.channel = "WHATSAPP";
        }
        if (this.deliveryStatus == null) {
            this.deliveryStatus = "QUEUED";
        }
        if (this.rsvpStatus == null) {
            this.rsvpStatus = "PENDING";
        }
        if (this.guestCount == null) {
            this.guestCount = 1;
        }
        if (this.retryCount == null) {
            this.retryCount = 0;
        }
        if (this.rsvpToken == null || this.rsvpToken.isBlank()) {
            this.rsvpToken = UUID.randomUUID().toString();
        }
    }

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
