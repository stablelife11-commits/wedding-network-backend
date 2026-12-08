package com.wedding.weddingnetwork.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MarriagePinResponse {
    private Long marriageId;
    private String husbandName;
    private String wifeName;
    private Short weddingYear;
    private String placeName;
    private String district;
    private String state;
    private BigDecimal latitude;
    private BigDecimal longitude;
}

