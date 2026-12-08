package com.wedding.weddingnetwork.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PersonSearchResponse {
    private Long personId;
    private String fullName;
    private String phoneNumber;
    private Short birthYear;
    private String gender;
    private String villageCity;
    private String tehsil;
    private String district;
    private String state;
    private String pincode;
    private String placeName;
}

