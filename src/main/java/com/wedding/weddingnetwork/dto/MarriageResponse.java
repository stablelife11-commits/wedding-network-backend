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
public class MarriageResponse {
    private Long marriageId;
    private Long husbandId;
    private String husbandName;
    private Long wifeId;
    private String wifeName;
    private Short weddingYear;
    private Long weddingLocationId;
    private LocationResponse weddingLocation;
    private Long inLawsLocationId;
    private LocationResponse inLawsLocation;
    private String status;
    private LocalDateTime createdAt;
}

