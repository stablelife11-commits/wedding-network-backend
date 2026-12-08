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
public class EventResponse {
    private Long eventId;
    private String eventTitle;
    private LocalDateTime eventDate;
    private Long venueLocationId;
    private LocationResponse venueLocation;
    private String venueStreetAddress;
    private Long hostPersonId;
    private String hostPersonName;
    private Long hostHubId;
    private Long bridePersonId;
    private String bridePersonName;
    private Long groomPersonId;
    private String groomPersonName;
    private String cardTemplateUrl;
    private String privacyLevel;
    private LocalDateTime createdAt;
}

