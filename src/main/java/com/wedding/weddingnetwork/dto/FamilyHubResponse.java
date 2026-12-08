package com.wedding.weddingnetwork.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FamilyHubResponse {
    private Long hubId;
    private String familyName;
    private String surname;
    private Long nativeLocationId;
    private LocationResponse nativeLocation;
    private Long headPersonId;
    private String headPersonName;
    private LocalDateTime createdAt;
}

