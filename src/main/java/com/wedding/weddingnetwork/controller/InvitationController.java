package com.wedding.weddingnetwork.controller;

import com.wedding.weddingnetwork.dto.*;
import com.wedding.weddingnetwork.service.InvitationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/invitations")
@RequiredArgsConstructor
public class InvitationController {

    private final InvitationService invitationService;

    @PostMapping("/enqueue/{eventId}")
    public ResponseEntity<EnqueueResponse> enqueueAll(
            @PathVariable("eventId") Long eventId,
            @RequestParam(value = "hubId", required = false) Long hubId,
            @RequestParam(value = "district", required = false) String district,
            @RequestParam(value = "addressScope", defaultValue = "CURRENT") String addressScope) {
        return ResponseEntity.ok(invitationService.enqueueAllForEvent(eventId, hubId, district, addressScope));
    }

    @PostMapping("/dispatch/{eventId}")
    public ResponseEntity<DispatchResponse> startDispatch(@PathVariable("eventId") Long eventId) {
        return ResponseEntity.ok(invitationService.triggerDispatch(eventId));
    }

    @GetMapping("/event/{eventId}")
    public ResponseEntity<PageResponse<InvitationResponse>> getInvitationsByEvent(
            @PathVariable("eventId") Long eventId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(invitationService.getInvitationsByEvent(eventId, page, size));
    }

    @PatchMapping("/rsvp/{invitationId}")
    public ResponseEntity<InvitationResponse> updateRsvp(
            @PathVariable("invitationId") Long invitationId,
            @Valid @RequestBody RsvpUpdateRequest request) {
        return ResponseEntity.ok(invitationService.updateRsvp(invitationId, request));
    }

    @PatchMapping("/rsvp/public/{rsvpToken}")
    public ResponseEntity<InvitationResponse> updatePublicRsvp(
            @PathVariable("rsvpToken") String rsvpToken,
            @Valid @RequestBody RsvpUpdateRequest request) {
        return ResponseEntity.ok(invitationService.updatePublicRsvp(rsvpToken, request));
    }

    @GetMapping("/stats/{eventId}")
    public ResponseEntity<InvitationStatsResponse> getStats(@PathVariable("eventId") Long eventId) {
        return ResponseEntity.ok(invitationService.getEventStats(eventId));
    }
}
