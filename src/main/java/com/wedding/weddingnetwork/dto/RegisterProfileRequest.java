package com.wedding.weddingnetwork.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RegisterProfileRequest {
    @NotBlank(message = "Registration token is required")
    private String registrationToken;

    @NotBlank(message = "Full name is required")
    private String fullName;

    @NotBlank(message = "Gender is required")
    @Pattern(regexp = "^(MALE|FEMALE|OTHER)$", message = "Gender must be MALE, FEMALE, or OTHER")
    private String gender;

    private Short birthYear;

    @Valid
    @NotNull(message = "Native address is required")
    private AddressInput nativeAddress;

    @Valid
    private AddressInput currentAddress;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AddressInput {
        @NotBlank(message = "State is required")
        private String state;

        @NotBlank(message = "District is required")
        private String district;

        @NotBlank(message = "Village or city is required")
        private String villageCity;

        private String placeName;
        private String tehsil;
        private String postOffice;

        @Pattern(regexp = "^$|^[0-9]{6}$", message = "Pincode must be a valid 6-digit Indian PIN code")
        private String pincode;

        private String streetAddress;

        @jakarta.validation.constraints.DecimalMin(value = "-90.0", message = "Latitude must be between -90 and 90")
        @jakarta.validation.constraints.DecimalMax(value = "90.0", message = "Latitude must be between -90 and 90")
        private java.math.BigDecimal latitude;

        @jakarta.validation.constraints.DecimalMin(value = "-180.0", message = "Longitude must be between -180 and 180")
        @jakarta.validation.constraints.DecimalMax(value = "180.0", message = "Longitude must be between -180 and 180")
        private java.math.BigDecimal longitude;

        private String googlePlaceId;
    }
}
