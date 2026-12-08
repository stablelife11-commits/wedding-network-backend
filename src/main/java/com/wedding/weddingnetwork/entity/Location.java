package com.wedding.weddingnetwork.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "locations")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Location {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long locationId;

    @Column(nullable = false, length = 150)
    private String placeName;

    @Column(nullable = false, length = 120)
    private String villageCity;

    @Column(length = 120)
    private String tehsil;

    @Column(nullable = false, length = 120)
    private String district;

    @Column(nullable = false, length = 100)
    private String state;

    @Column(length = 120)
    private String postOffice;

    @Column(length = 6, columnDefinition = "CHAR(6)")
    private String pincode;

    @Column(precision = 10, scale = 8)
    private BigDecimal latitude;

    @Column(precision = 11, scale = 8)
    private BigDecimal longitude;

    @Column(length = 255)
    private String googlePlaceId;

    @Column(name = "canonical_key", insertable = false, updatable = false, length = 400)
    private String canonicalKey;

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
        if ((this.placeName == null || this.placeName.isBlank()) && this.villageCity != null) {
            this.placeName = this.villageCity;
        }
    }

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
