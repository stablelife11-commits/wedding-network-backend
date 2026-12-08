package com.wedding.weddingnetwork.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AuthTokenResponse {
    private String accessToken;
    private String refreshToken;
    private Long expiresInSeconds;
    private String registrationToken;
    private boolean registered;
    private Long personId;
    private String fullName;
    private String phoneNumber;
    private Long hubId;
    private String role;
    private String message;
}

