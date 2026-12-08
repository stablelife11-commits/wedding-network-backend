package com.wedding.weddingnetwork.service;

import com.wedding.weddingnetwork.dto.*;
import com.wedding.weddingnetwork.entity.Event;
import com.wedding.weddingnetwork.entity.Invitation;
import com.wedding.weddingnetwork.entity.Location;
import com.wedding.weddingnetwork.entity.Person;
import com.wedding.weddingnetwork.exception.BadRequestException;
import com.wedding.weddingnetwork.exception.ResourceNotFoundException;
import com.wedding.weddingnetwork.exception.UnauthorizedException;
import com.wedding.weddingnetwork.repository.EventRepository;
import com.wedding.weddingnetwork.repository.InvitationRepository;
import com.wedding.weddingnetwork.repository.LocationRepository;
import com.wedding.weddingnetwork.repository.PersonRepository;
import com.wedding.weddingnetwork.security.AuthorizationService;
import com.wedding.weddingnetwork.util.PhoneNumberUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class InvitationService {

    private final InvitationRepository invitationRepository;
    private final EventRepository eventRepository;
    private final PersonRepository personRepository;
    private final LocationRepository locationRepository;
    private final AuthorizationService authorizationService;
    private final InvitationDispatchWorker dispatchWorker;
    private final ObjectMapper objectMapper;

    @Value("${app.whatsapp.app-secret:}")
    private String whatsappAppSecret;

    @Transactional
    public EnqueueResponse enqueueAllForEvent(Long eventId, Long hubId, String district, String addressScope) {
        Event event = eventRepository.findByEventIdAndDeletedAtIsNull(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with ID: " + eventId));
        authorizationService.assertCanManageEvent(event);

        String scope = normalizeAddressScope(addressScope);
        String cleanDistrict = (district != null && !district.trim().isEmpty()) ? district.trim() : null;

        long eligiblePool = invitationRepository.countEligibleTargetPool(hubId, cleanDistrict, scope);
        int newlyQueued = invitationRepository.bulkEnqueueForEvent(eventId, hubId, cleanDistrict, scope);
        long skipped = Math.max(0L, eligiblePool - newlyQueued);

        return EnqueueResponse.builder()
                .eventId(eventId)
                .hubId(hubId)
                .district(cleanDistrict)
                .addressScope(scope)
                .newlyQueued(newlyQueued)
                .skippedOrDuplicate(skipped)
                .message("Bulk enqueue operation completed successfully")
                .build();
    }

    public DispatchResponse triggerDispatch(Long eventId) {
        Event event = eventRepository.findByEventIdAndDeletedAtIsNull(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with ID: " + eventId));
        authorizationService.assertCanManageEvent(event);

        dispatchWorker.processAvailableBatchesAsync();
        return DispatchResponse.builder()
                .status("DISPATCH_STARTED")
                .claimedCount(0)
                .message("Durable queue worker triggered for event " + eventId)
                .build();
    }

    @Transactional(readOnly = true)
    public PageResponse<InvitationResponse> getInvitationsByEvent(Long eventId, int page, int size) {
        Event event = eventRepository.findByEventIdAndDeletedAtIsNull(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with ID: " + eventId));
        authorizationService.assertCanManageEvent(event);

        int validPage = Math.max(page, 0);
        int validSize = (size <= 0) ? 20 : Math.min(size, 100);
        Pageable pageable = PageRequest.of(validPage, validSize, Sort.by("invitationId").ascending());
        Page<Invitation> invPage = invitationRepository.findByEventId(eventId, pageable);

        Set<Long> personIds = invPage.getContent().stream().map(Invitation::getPersonId).collect(Collectors.toSet());
        Map<Long, Person> persons = personIds.isEmpty()
                ? Collections.emptyMap()
                : personRepository.findActiveByIds(personIds).stream()
                .collect(Collectors.toMap(Person::getPersonId, Function.identity()));

        Set<Long> locIds = persons.values().stream()
                .map(p -> p.getCurrentLocationId() != null ? p.getCurrentLocationId() : p.getNativeLocationId())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Location> locations = locIds.isEmpty()
                ? Collections.emptyMap()
                : locationRepository.findAllById(locIds).stream()
                .collect(Collectors.toMap(Location::getLocationId, Function.identity()));

        Page<InvitationResponse> mapped = invPage.map(inv -> toResponse(inv, persons, locations));
        return PageResponse.from(mapped);
    }

    @Transactional
    public InvitationResponse updateRsvp(Long invitationId, RsvpUpdateRequest request) {
        Invitation inv = invitationRepository.findById(invitationId)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation not found with ID: " + invitationId));
        Event event = eventRepository.findByEventIdAndDeletedAtIsNull(inv.getEventId())
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with ID: " + inv.getEventId()));

        authorizationService.assertCanUpdateRsvp(inv, event);
        return applyRsvpUpdate(inv, request);
    }

    @Transactional
    public InvitationResponse updatePublicRsvp(String rsvpToken, RsvpUpdateRequest request) {
        if (rsvpToken == null || rsvpToken.isBlank()) {
            throw new BadRequestException("RSVP token is required");
        }
        Invitation inv = invitationRepository.findByRsvpToken(rsvpToken.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Invalid or unknown RSVP token"));
        return applyRsvpUpdate(inv, request);
    }

    @Transactional(readOnly = true)
    public InvitationStatsResponse getEventStats(Long eventId) {
        Event event = eventRepository.findByEventIdAndDeletedAtIsNull(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with ID: " + eventId));
        authorizationService.assertCanManageEvent(event);

        InvitationRepository.EventInvitationStats stats = invitationRepository.getEventInvitationStats(eventId);
        return InvitationStatsResponse.builder()
                .eventId(eventId)
                .totalInvitations(stats != null ? stats.getTotalInvitations() : 0L)
                .queued(stats != null ? stats.getQueued() : 0L)
                .processing(stats != null ? stats.getProcessing() : 0L)
                .sent(stats != null ? stats.getSent() : 0L)
                .delivered(stats != null ? stats.getDelivered() : 0L)
                .failed(stats != null ? stats.getFailed() : 0L)
                .totalConfirmedGuests(stats != null ? stats.getConfirmedGuests() : 0L)
                .declinedGuests(stats != null ? stats.getDeclinedGuests() : 0L)
                .maybeGuests(stats != null ? stats.getMaybeGuests() : 0L)
                .pendingRsvp(stats != null ? stats.getPendingRsvp() : 0L)
                .build();
    }

    @Transactional
    public void processWhatsappWebhook(String rawPayload, String signatureHeader) {
        if (whatsappAppSecret != null && !whatsappAppSecret.isBlank()) {
            verifyMetaSignature(rawPayload, signatureHeader, whatsappAppSecret);
        }

        try {
            JsonNode root = objectMapper.readTree(rawPayload);
            JsonNode entries = root.path("entry");
            if (!entries.isArray()) {
                return;
            }
            for (JsonNode entry : entries) {
                for (JsonNode change : entry.path("changes")) {
                    for (JsonNode statusNode : change.path("value").path("statuses")) {
                        String messageId = statusNode.path("id").asString(null);
                        String status = statusNode.path("status").asString("").toLowerCase();
                        if (messageId != null && !messageId.isBlank()) {
                            updateDeliveryStatusFromWebhook(messageId, status);
                        }
                    }
                }
            }
        } catch (UnauthorizedException ue) {
            throw ue;
        } catch (Exception ex) {
            log.warn("Failed to parse WhatsApp webhook payload: {}", ex.getMessage());
            throw new BadRequestException("Invalid WhatsApp webhook payload");
        }
    }

    private void updateDeliveryStatusFromWebhook(String providerMessageId, String status) {
        invitationRepository.findByProviderMessageId(providerMessageId).ifPresent(inv -> {
            switch (status) {
                case "delivered", "read" -> inv.setDeliveryStatus("DELIVERED");
                case "sent" -> {
                    if (!"DELIVERED".equals(inv.getDeliveryStatus())) {
                        inv.setDeliveryStatus("SENT");
                    }
                }
                case "failed" -> inv.setDeliveryStatus("FAILED");
                default -> {
                    return;
                }
            }
            inv.setUpdatedAt(LocalDateTime.now());
            invitationRepository.save(inv);
        });
    }

    private void verifyMetaSignature(String payload, String signatureHeader, String secret) {
        if (signatureHeader == null || !signatureHeader.startsWith("sha256=")) {
            throw new UnauthorizedException("Missing or malformed X-Hub-Signature-256 header");
        }
        String providedHex = signatureHeader.substring("sha256=".length()).trim().toLowerCase();
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] computed = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            String expectedHex = HexFormat.of().formatHex(computed);
            if (!MessageDigest.isEqual(
                    expectedHex.getBytes(StandardCharsets.UTF_8),
                    providedHex.getBytes(StandardCharsets.UTF_8))) {
                throw new UnauthorizedException("Invalid webhook signature");
            }
        } catch (UnauthorizedException ue) {
            throw ue;
        } catch (Exception ex) {
            throw new UnauthorizedException("Webhook signature verification failed");
        }
    }

    private InvitationResponse applyRsvpUpdate(Invitation inv, RsvpUpdateRequest request) {
        inv.setRsvpStatus(request.getStatus().toUpperCase().trim());
        if (request.getGuestCount() != null) {
            inv.setGuestCount(request.getGuestCount());
        }
        inv.setUpdatedAt(LocalDateTime.now());
        Invitation saved = invitationRepository.save(inv);

        Map<Long, Person> persons = personRepository.findActiveByIds(List.of(saved.getPersonId())).stream()
                .collect(Collectors.toMap(Person::getPersonId, Function.identity()));
        Person p = persons.get(saved.getPersonId());
        Map<Long, Location> locations = Collections.emptyMap();
        if (p != null) {
            Long locId = p.getCurrentLocationId() != null ? p.getCurrentLocationId() : p.getNativeLocationId();
            if (locId != null) {
                locations = locationRepository.findById(locId)
                        .map(l -> Map.of(l.getLocationId(), l))
                        .orElse(Collections.emptyMap());
            }
        }
        return toResponse(saved, persons, locations);
    }

    private InvitationResponse toResponse(
            Invitation inv, Map<Long, Person> persons, Map<Long, Location> locations) {
        Person p = persons.get(inv.getPersonId());
        String guestName = p != null ? p.getFullName() : null;
        String maskedPhone = p != null ? PhoneNumberUtil.maskPhone(p.getPhoneNumber()) : null;
        String cityDistrict = null;
        if (p != null) {
            Long locId = p.getCurrentLocationId() != null ? p.getCurrentLocationId() : p.getNativeLocationId();
            if (locId != null && locations.containsKey(locId)) {
                Location loc = locations.get(locId);
                cityDistrict = loc.getVillageCity() + ", " + loc.getDistrict();
            }
        }

        return InvitationResponse.builder()
                .invitationId(inv.getInvitationId())
                .eventId(inv.getEventId())
                .personId(inv.getPersonId())
                .guestName(guestName)
                .maskedPhoneNumber(maskedPhone)
                .cityDistrict(cityDistrict)
                .channel(inv.getChannel())
                .deliveryStatus(inv.getDeliveryStatus())
                .retryCount(inv.getRetryCount())
                .rsvpStatus(inv.getRsvpStatus())
                .guestCount(inv.getGuestCount())
                .updatedAt(inv.getUpdatedAt())
                .build();
    }

    private String normalizeAddressScope(String scope) {
        if (scope == null || scope.isBlank()) {
            return "CURRENT";
        }
        String upper = scope.toUpperCase().trim();
        if (!"CURRENT".equals(upper) && !"NATIVE".equals(upper)) {
            throw new BadRequestException("addressScope must be CURRENT or NATIVE");
        }
        return upper;
    }
}
