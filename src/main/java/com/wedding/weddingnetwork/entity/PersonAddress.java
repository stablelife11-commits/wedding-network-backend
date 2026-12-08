package com.wedding.weddingnetwork.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "person_addresses")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PersonAddress {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long addressId;

    @Column(nullable = false)
    private Long personId;

    @Column(nullable = false)
    private Long locationId;

    @Column(nullable = false, length = 20)
    private String addressType; // NATIVE, CURRENT, IN_LAWS, OTHER

    @Column(length = 255)
    private String streetAddress;

    @Builder.Default
    @Column(nullable = false)
    private Boolean isPrimary = true;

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
        if (this.isPrimary == null) {
            this.isPrimary = true;
        }
    }

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}

