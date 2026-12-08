package com.wedding.weddingnetwork.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventRequest {
    @NotBlank(message = "Event title is required")
    private String eventTitle;

    @NotNull(message = "Event date is required")
    private LocalDateTime eventDate;

    private Long venueLocationId;
    private String venueStreetAddress;
    private Long hostHubId;
    private Long bridePersonId;
    private Long groomPersonId;
    private String cardTemplateUrl;

    @Pattern(regexp = "^(PUBLIC|FAMILY_NETWORK|INVITE_ONLY)$", message = "Privacy level must be PUBLIC, FAMILY_NETWORK, or INVITE_ONLY")
    private String privacyLevel;
}

