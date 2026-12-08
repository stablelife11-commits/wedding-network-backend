package com.wedding.weddingnetwork.service;

import com.wedding.weddingnetwork.dto.*;
import com.wedding.weddingnetwork.entity.FamilyHub;
import com.wedding.weddingnetwork.entity.Location;
import com.wedding.weddingnetwork.entity.Person;
import com.wedding.weddingnetwork.exception.ResourceNotFoundException;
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
public class FamilyHubService {

    private final FamilyHubRepository familyHubRepository;
    private final PersonRepository personRepository;
    private final LocationRepository locationRepository;
    private final LocationService locationService;
    private final PersonService personService;
    private final PersonAddressService personAddressService;
    private final AuthorizationService authorizationService;

    @Transactional
    public FamilyHubResponse createFamilyHub(FamilyHubRequest req) {
        AuthenticatedUser currentUser = authorizationService.requireCurrentUser();
        Long headPersonId = req.getHeadPersonId() != null ? req.getHeadPersonId() : currentUser.personId();

        validateForeignKeys(req.getNativeLocationId(), headPersonId);

        FamilyHub hub = FamilyHub.builder()
                .familyName(req.getFamilyName().trim())
                .surname(req.getSurname() != null ? req.getSurname().trim() : null)
                .nativeLocationId(req.getNativeLocationId())
                .headPersonId(headPersonId)
                .build();
        FamilyHub saved = familyHubRepository.save(hub);
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<FamilyHubResponse> getFamilyHubs(int page, int size) {
        int validPage = Math.max(page, 0);
        int validSize = (size <= 0) ? 20 : Math.min(size, 100);
        Pageable pageable = PageRequest.of(validPage, validSize, Sort.by("familyName").ascending());
        Page<FamilyHub> hubPage = familyHubRepository.findByDeletedAtIsNull(pageable);
        return PageResponse.from(hydrateHubs(hubPage));
    }

    @Transactional(readOnly = true)
    public FamilyHubResponse getFamilyHubById(Long hubId) {
        FamilyHub hub = familyHubRepository.findByHubIdAndDeletedAtIsNull(hubId)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyHub not found with ID: " + hubId));
        return toResponse(hub);
    }

    @Transactional
    public FamilyHubResponse updateFamilyHub(Long hubId, FamilyHubRequest req) {
        FamilyHub hub = familyHubRepository.findByHubIdAndDeletedAtIsNull(hubId)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyHub not found with ID: " + hubId));
        authorizationService.assertCanManageHub(hub);
        validateForeignKeys(req.getNativeLocationId(), req.getHeadPersonId());

        hub.setFamilyName(req.getFamilyName().trim());
        hub.setSurname(req.getSurname() != null ? req.getSurname().trim() : null);
        hub.setNativeLocationId(req.getNativeLocationId());
        if (req.getHeadPersonId() != null) {
            hub.setHeadPersonId(req.getHeadPersonId());
        }
        return toResponse(familyHubRepository.save(hub));
    }

    @Transactional
    public void deleteFamilyHub(Long hubId) {
        FamilyHub hub = familyHubRepository.findByHubIdAndDeletedAtIsNull(hubId)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyHub not found with ID: " + hubId));
        authorizationService.assertCanManageHub(hub);
        hub.setDeletedAt(LocalDateTime.now());
        familyHubRepository.save(hub);
    }

    @Transactional(readOnly = true)
    public List<PersonResponse> getHubMembers(Long hubId) {
        if (!familyHubRepository.existsByHubIdAndDeletedAtIsNull(hubId)) {
            throw new ResourceNotFoundException("FamilyHub not found with ID: " + hubId);
        }
        List<Person> members = personRepository.findByHubIdAndDeletedAtIsNull(hubId);
        List<Long> memberIds = members.stream().map(Person::getPersonId).toList();
        Map<Long, List<PersonAddressResponse>> addrMap = personAddressService.getAddressMapForPersons(memberIds);
        AuthenticatedUser viewer = authorizationService.getCurrentUserOrNull();

        return members.stream()
                .map(p -> personService.toResponse(p, addrMap.getOrDefault(p.getPersonId(), Collections.emptyList()), viewer))
                .toList();
    }

    private void validateForeignKeys(Long nativeLocationId, Long headPersonId) {
        if (nativeLocationId != null && !locationRepository.existsById(nativeLocationId)) {
            throw new ResourceNotFoundException("Native location not found with ID: " + nativeLocationId);
        }
        if (headPersonId != null && !personRepository.existsByPersonIdAndDeletedAtIsNull(headPersonId)) {
            throw new ResourceNotFoundException("Head person not found with ID: " + headPersonId);
        }
    }

    private Page<FamilyHubResponse> hydrateHubs(Page<FamilyHub> hubPage) {
        Set<Long> locIds = new HashSet<>();
        Set<Long> headIds = new HashSet<>();
        for (FamilyHub h : hubPage.getContent()) {
            if (h.getNativeLocationId() != null) locIds.add(h.getNativeLocationId());
            if (h.getHeadPersonId() != null) headIds.add(h.getHeadPersonId());
        }

        Map<Long, LocationResponse> locMap = locIds.isEmpty()
                ? Collections.emptyMap()
                : locationRepository.findAllById(locIds).stream()
                .collect(Collectors.toMap(Location::getLocationId, locationService::toResponse));

        Map<Long, String> headNames = headIds.isEmpty()
                ? Collections.emptyMap()
                : personRepository.findActiveByIds(headIds).stream()
                .collect(Collectors.toMap(Person::getPersonId, Person::getFullName));

        return hubPage.map(h -> FamilyHubResponse.builder()
                .hubId(h.getHubId())
                .familyName(h.getFamilyName())
                .surname(h.getSurname())
                .nativeLocationId(h.getNativeLocationId())
                .nativeLocation(h.getNativeLocationId() != null ? locMap.get(h.getNativeLocationId()) : null)
                .headPersonId(h.getHeadPersonId())
                .headPersonName(h.getHeadPersonId() != null ? headNames.get(h.getHeadPersonId()) : null)
                .createdAt(h.getCreatedAt())
                .build());
    }

    private FamilyHubResponse toResponse(FamilyHub h) {
        LocationResponse loc = h.getNativeLocationId() != null
                ? locationRepository.findById(h.getNativeLocationId()).map(locationService::toResponse).orElse(null)
                : null;
        String headName = h.getHeadPersonId() != null
                ? personRepository.findByPersonIdAndDeletedAtIsNull(h.getHeadPersonId()).map(Person::getFullName).orElse(null)
                : null;

        return FamilyHubResponse.builder()
                .hubId(h.getHubId())
                .familyName(h.getFamilyName())
                .surname(h.getSurname())
                .nativeLocationId(h.getNativeLocationId())
                .nativeLocation(loc)
                .headPersonId(h.getHeadPersonId())
                .headPersonName(headName)
                .createdAt(h.getCreatedAt())
                .build();
    }
}
