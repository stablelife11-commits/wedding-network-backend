package com.wedding.weddingnetwork.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PersonResponse {
    private Long personId;
    private String fullName;
    private String gender;
    private String phoneNumber;
    private Boolean whatsappOptIn;
    private Short birthYear;
    private Boolean isAlive;
    private Long fatherId;
    private Long motherId;
    private Long hubId;
    private Long siblingGroupId;
    private Long nativeLocationId;
    private Long currentLocationId;
    private List<PersonAddressResponse> addresses;
    private LocalDateTime createdAt;
}

