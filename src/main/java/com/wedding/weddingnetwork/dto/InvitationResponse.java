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
public class InvitationResponse {
    private Long invitationId;
    private Long eventId;
    private Long personId;
    private String guestName;
    private String maskedPhoneNumber;
    private String cityDistrict;
    private String channel;
    private String deliveryStatus;
    private Integer retryCount;
    private String rsvpStatus;
    private Integer guestCount;
    private LocalDateTime updatedAt;
}

