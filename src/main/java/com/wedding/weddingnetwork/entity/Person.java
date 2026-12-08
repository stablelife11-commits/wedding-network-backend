package com.wedding.weddingnetwork.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "persons")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Person {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long personId;

    @Column(nullable = false, length = 150)
    private String fullName;

    @Column(length = 10)
    private String gender; // MALE, FEMALE, OTHER

    @Column(length = 20, unique = true)
    private String phoneNumber;

    @Builder.Default
    @Column(nullable = false)
    private Boolean whatsappOptIn = true;

    private Short birthYear;

    @Builder.Default
    @Column(nullable = false)
    private Boolean isAlive = true;

    private Long fatherId;
    private Long motherId;
    private Long hubId;
    private Long siblingGroupId;
    private Long nativeLocationId;
    private Long currentLocationId;

    @Version
    @Builder.Default
    @Column(nullable = false)
    private Long version = 0L;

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
        if (this.whatsappOptIn == null) {
            this.whatsappOptIn = true;
        }
        if (this.isAlive == null) {
            this.isAlive = true;
        }
        if (this.version == null) {
            this.version = 0L;
        }
    }

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
