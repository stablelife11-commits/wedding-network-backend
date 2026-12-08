package com.wedding.weddingnetwork.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InvitationStatsResponse {
    private Long eventId;
    private Long totalInvitations;
    private Long queued;
    private Long processing;
    private Long sent;
    private Long delivered;
    private Long failed;
    private Long totalConfirmedGuests;
    private Long declinedGuests;
    private Long maybeGuests;
    private Long pendingRsvp;
}

