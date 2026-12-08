package com.wedding.weddingnetwork.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PersonAddressResponse {
    private Long addressId;
    private Long personId;
    private String addressType;
    private String streetAddress;
    private Boolean isPrimary;
    private LocationResponse location;
}

