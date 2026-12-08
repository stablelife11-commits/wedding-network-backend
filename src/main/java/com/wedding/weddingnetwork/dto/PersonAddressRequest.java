package com.wedding.weddingnetwork.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PersonAddressRequest {
    @NotBlank(message = "Address type is required")
    @Pattern(regexp = "^(NATIVE|CURRENT|IN_LAWS|OTHER)$", message = "Address type must be NATIVE, CURRENT, IN_LAWS, or OTHER")
    private String addressType;

    private String streetAddress;

    private Boolean isPrimary;

    private Long locationId;

    @Valid
    private LocationRequest location;
}

