package com.wedding.weddingnetwork.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Entity
@Table(name = "india_pincode_master")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IndiaPincodeMaster {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 6, columnDefinition = "CHAR(6)")
    private String pincode;

    @Column(nullable = false, length = 120)
    private String postOffice;

    @Column(length = 120)
    private String tehsil;

    @Column(nullable = false, length = 120)
    private String district;

    @Column(nullable = false, length = 100)
    private String state;

    @Column(precision = 10, scale = 8)
    private BigDecimal latitude;

    @Column(precision = 11, scale = 8)
    private BigDecimal longitude;
}

