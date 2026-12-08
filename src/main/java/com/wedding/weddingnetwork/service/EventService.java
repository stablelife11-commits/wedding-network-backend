package com.wedding.weddingnetwork.service;

import com.wedding.weddingnetwork.dto.EventRequest;
import com.wedding.weddingnetwork.dto.EventResponse;
import com.wedding.weddingnetwork.dto.LocationResponse;
import com.wedding.weddingnetwork.dto.PageResponse;
import com.wedding.weddingnetwork.entity.Event;
import com.wedding.weddingnetwork.entity.Location;
import com.wedding.weddingnetwork.entity.Person;
import com.wedding.weddingnetwork.exception.ResourceNotFoundException;
import com.wedding.weddingnetwork.repository.EventRepository;
import com.wedding.weddingnetwork.repository.FamilyHubRepository;
import com.wedding.weddingnetwork.repository.LocationRepository;
import com.wedding.weddingnetwork.repository.PersonRepository;
import com.wedding.weddingnetwork.security.AuthenticatedUser;
import com.wedding.weddingnetwork.security.AuthorizationService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class EventService {

    private final EventRepository eventRepository;
    private final LocationRepository locationRepository;
    private final PersonRepository personRepository;
    private final FamilyHubRepository familyHubRepository;
    private final LocationService locationService;
    private final AuthorizationService authorizationService;

    @Transactional
    public EventResponse createEvent(EventRequest req) {
        AuthenticatedUser currentUser = authorizationService.requireCurrentUser();
        validateForeignKeys(req);

        Event event = Event.builder()
                .eventTitle(req.getEventTitle().trim())
                .eventDate(req.getEventDate())
                .venueLocationId(req.getVenueLocationId())
                .venueStreetAddress(trimToNull(req.getVenueStreetAddress()))
                .hostPersonId(currentUser.personId())
                .hostHubId(req.getHostHubId() != null ? req.getHostHubId() : currentUser.hubId())
                .bridePersonId(req.getBridePersonId())
                .groomPersonId(req.getGroomPersonId())
                .cardTemplateUrl(trimToNull(req.getCardTemplateUrl()))
                .privacyLevel(req.getPrivacyLevel() != null ? req.getPrivacyLevel().toUpperCase() : "INVITE_ONLY")
                .build();

        return toResponse(eventRepository.save(event));
    }

    @Transactional(readOnly = true)
    public PageResponse<EventResponse> getEvents(int page, int size) {
        int validPage = Math.max(page, 0);
        int validSize = (size <= 0) ? 20 : Math.min(size, 100);
        Pageable pageable = PageRequest.of(validPage, validSize, Sort.by("eventDate").descending());
        Page<Event> eventPage = eventRepository.findByDeletedAtIsNull(pageable);
        return PageResponse.from(hydrateEvents(eventPage));
    }

    @Transactional(readOnly = true)
    public PageResponse<EventResponse> getMyEvents(int page, int size) {
        AuthenticatedUser currentUser = authorizationService.requireCurrentUser();
        int validPage = Math.max(page, 0);
        int validSize = (size <= 0) ? 20 : Math.min(size, 100);
        Pageable pageable = PageRequest.of(validPage, validSize);
        Page<Event> eventPage = eventRepository.findMyEvents(currentUser.personId(), currentUser.hubId(), pageable);
        return PageResponse.from(hydrateEvents(eventPage));
    }

    @Transactional(readOnly = true)
    public Event getActiveEntity(Long eventId) {
        return eventRepository.findByEventIdAndDeletedAtIsNull(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with ID: " + eventId));
    }

    @Transactional(readOnly = true)
    public EventResponse getEventById(Long eventId) {
        return toResponse(getActiveEntity(eventId));
    }

    @Transactional
    public EventResponse updateEvent(Long eventId, EventRequest req) {
        Event event = getActiveEntity(eventId);
        authorizationService.assertCanManageEvent(event);
        validateForeignKeys(req);

        event.setEventTitle(req.getEventTitle().trim());
        event.setEventDate(req.getEventDate());
        event.setVenueLocationId(req.getVenueLocationId());
        event.setVenueStreetAddress(trimToNull(req.getVenueStreetAddress()));
        if (req.getHostHubId() != null) {
            event.setHostHubId(req.getHostHubId());
        }
        event.setBridePersonId(req.getBridePersonId());
        event.setGroomPersonId(req.getGroomPersonId());
        event.setCardTemplateUrl(trimToNull(req.getCardTemplateUrl()));
        if (req.getPrivacyLevel() != null) {
            event.setPrivacyLevel(req.getPrivacyLevel().toUpperCase());
        }

        return toResponse(eventRepository.save(event));
    }

    @Transactional
    public void deleteEvent(Long eventId) {
        Event event = getActiveEntity(eventId);
        authorizationService.assertCanManageEvent(event);
        event.setDeletedAt(LocalDateTime.now());
        eventRepository.save(event);
    }

    private void validateForeignKeys(EventRequest req) {
        if (req.getVenueLocationId() != null && !locationRepository.existsById(req.getVenueLocationId())) {
            throw new ResourceNotFoundException("Venue location not found with ID: " + req.getVenueLocationId());
        }
        if (req.getHostHubId() != null && !familyHubRepository.existsByHubIdAndDeletedAtIsNull(req.getHostHubId())) {
            throw new ResourceNotFoundException("Host family hub not found with ID: " + req.getHostHubId());
        }
        if (req.getBridePersonId() != null && !personRepository.existsByPersonIdAndDeletedAtIsNull(req.getBridePersonId())) {
            throw new ResourceNotFoundException("Bride person not found with ID: " + req.getBridePersonId());
        }
        if (req.getGroomPersonId() != null && !personRepository.existsByPersonIdAndDeletedAtIsNull(req.getGroomPersonId())) {
            throw new ResourceNotFoundException("Groom person not found with ID: " + req.getGroomPersonId());
        }
    }

    private Page<EventResponse> hydrateEvents(Page<Event> eventPage) {
        Set<Long> locIds = new HashSet<>();
        Set<Long> personIds = new HashSet<>();
        for (Event e : eventPage.getContent()) {
            if (e.getVenueLocationId() != null) locIds.add(e.getVenueLocationId());
            if (e.getHostPersonId() != null) personIds.add(e.getHostPersonId());
            if (e.getBridePersonId() != null) personIds.add(e.getBridePersonId());
            if (e.getGroomPersonId() != null) personIds.add(e.getGroomPersonId());
        }

        Map<Long, LocationResponse> locMap = locIds.isEmpty()
                ? Collections.emptyMap()
                : locationRepository.findAllById(locIds).stream()
                .collect(Collectors.toMap(Location::getLocationId, locationService::toResponse));

        Map<Long, String> personNames = personIds.isEmpty()
                ? Collections.emptyMap()
                : personRepository.findActiveByIds(personIds).stream()
                .collect(Collectors.toMap(Person::getPersonId, Person::getFullName));

        return eventPage.map(e -> mapEvent(e, locMap, personNames));
    }

    private EventResponse toResponse(Event e) {
        Set<Long> personIds = new HashSet<>();
        if (e.getHostPersonId() != null) personIds.add(e.getHostPersonId());
        if (e.getBridePersonId() != null) personIds.add(e.getBridePersonId());
        if (e.getGroomPersonId() != null) personIds.add(e.getGroomPersonId());

        Map<Long, LocationResponse> locMap = e.getVenueLocationId() != null
                ? locationRepository.findById(e.getVenueLocationId())
                .map(l -> Map.of(l.getLocationId(), locationService.toResponse(l)))
                .orElse(Collections.emptyMap())
                : Collections.emptyMap();

        Map<Long, String> personNames = personIds.isEmpty()
                ? Collections.emptyMap()
                : personRepository.findActiveByIds(personIds).stream()
                .collect(Collectors.toMap(Person::getPersonId, Person::getFullName));

        return mapEvent(e, locMap, personNames);
    }

    private EventResponse mapEvent(Event e, Map<Long, LocationResponse> locMap, Map<Long, String> personNames) {
        return EventResponse.builder()
                .eventId(e.getEventId())
                .eventTitle(e.getEventTitle())
                .eventDate(e.getEventDate())
                .venueLocationId(e.getVenueLocationId())
                .venueLocation(e.getVenueLocationId() != null ? locMap.get(e.getVenueLocationId()) : null)
                .venueStreetAddress(e.getVenueStreetAddress())
                .hostPersonId(e.getHostPersonId())
                .hostPersonName(e.getHostPersonId() != null ? personNames.get(e.getHostPersonId()) : null)
                .hostHubId(e.getHostHubId())
                .bridePersonId(e.getBridePersonId())
                .bridePersonName(e.getBridePersonId() != null ? personNames.get(e.getBridePersonId()) : null)
                .groomPersonId(e.getGroomPersonId())
                .groomPersonName(e.getGroomPersonId() != null ? personNames.get(e.getGroomPersonId()) : null)
                .cardTemplateUrl(e.getCardTemplateUrl())
                .privacyLevel(e.getPrivacyLevel())
                .createdAt(e.getCreatedAt())
                .build();
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
