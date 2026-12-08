package com.wedding.weddingnetwork.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PincodeLookupResponse {
    private String pincode;
    private String state;
    private String district;
    private String tehsil;
    private List<String> postOffices;
    private BigDecimal latitude;
    private BigDecimal longitude;
}

