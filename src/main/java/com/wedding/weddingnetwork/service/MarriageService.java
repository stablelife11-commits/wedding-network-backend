package com.wedding.weddingnetwork.service;

import com.wedding.weddingnetwork.dto.LocationResponse;
import com.wedding.weddingnetwork.dto.MarriagePinResponse;
import com.wedding.weddingnetwork.dto.MarriageRequest;
import com.wedding.weddingnetwork.dto.MarriageResponse;
import com.wedding.weddingnetwork.entity.Location;
import com.wedding.weddingnetwork.entity.Marriage;
import com.wedding.weddingnetwork.entity.Person;
import com.wedding.weddingnetwork.exception.BadRequestException;
import com.wedding.weddingnetwork.exception.ForbiddenException;
import com.wedding.weddingnetwork.exception.ResourceNotFoundException;
import com.wedding.weddingnetwork.repository.LocationRepository;
import com.wedding.weddingnetwork.repository.MarriageRepository;
import com.wedding.weddingnetwork.repository.PersonRepository;
import com.wedding.weddingnetwork.security.AuthorizationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MarriageService {

    private final MarriageRepository marriageRepository;
    private final PersonRepository personRepository;
    private final LocationRepository locationRepository;
    private final LocationService locationService;
    private final AuthorizationService authorizationService;

    @Transactional(readOnly = true)
    public MarriageResponse getMarriageById(Long marriageId) {
        Marriage marriage = marriageRepository.findById(marriageId)
                .orElseThrow(() -> new ResourceNotFoundException("Marriage not found with ID: " + marriageId));
        return toResponse(marriage);
    }

    @Transactional
    public MarriageResponse addMarriage(MarriageRequest req) {
        validateMarriageIntegrity(null, req);
        assertCanModifyMarriage(req.getHusbandId(), req.getWifeId());

        Marriage marriage = Marriage.builder()
                .husbandId(req.getHusbandId())
                .wifeId(req.getWifeId())
                .weddingYear(req.getWeddingYear())
                .weddingLocationId(req.getWeddingLocationId())
                .inLawsLocationId(req.getInLawsLocationId())
                .status(req.getStatus() != null ? req.getStatus().toUpperCase() : "ACTIVE")
                .build();

        return toResponse(marriageRepository.save(marriage));
    }

    @Transactional
    public MarriageResponse updateMarriage(Long marriageId, MarriageRequest req) {
        Marriage marriage = marriageRepository.findById(marriageId)
                .orElseThrow(() -> new ResourceNotFoundException("Marriage not found with ID: " + marriageId));
        validateMarriageIntegrity(marriageId, req);
        assertCanModifyMarriage(marriage.getHusbandId(), marriage.getWifeId());

        marriage.setHusbandId(req.getHusbandId());
        marriage.setWifeId(req.getWifeId());
        marriage.setWeddingYear(req.getWeddingYear());
        marriage.setWeddingLocationId(req.getWeddingLocationId());
        marriage.setInLawsLocationId(req.getInLawsLocationId());
        if (req.getStatus() != null) {
            marriage.setStatus(req.getStatus().toUpperCase());
        }

        return toResponse(marriageRepository.save(marriage));
    }

    @Transactional
    public void deleteMarriage(Long marriageId) {
        Marriage marriage = marriageRepository.findById(marriageId)
                .orElseThrow(() -> new ResourceNotFoundException("Marriage not found with ID: " + marriageId));
        assertCanModifyMarriage(marriage.getHusbandId(), marriage.getWifeId());
        marriageRepository.delete(marriage);
    }

    @Transactional(readOnly = true)
    public List<MarriagePinResponse> getMarriagesInBounds(
            BigDecimal minLat, BigDecimal maxLat, BigDecimal minLng, BigDecimal maxLng) {
        if (minLat == null || maxLat == null || minLng == null || maxLng == null) {
            throw new BadRequestException("Bounding box parameters (minLat, maxLat, minLng, maxLng) are all required");
        }
        if (minLat.compareTo(maxLat) > 0) {
            throw new BadRequestException("minLat cannot be greater than maxLat");
        }
        if (minLng.compareTo(maxLng) > 0) {
            throw new BadRequestException("minLng cannot be greater than maxLng");
        }
        return marriageRepository.findMarriagesInBounds(minLat, maxLat, minLng, maxLng).stream()
                .map(pin -> MarriagePinResponse.builder()
                        .marriageId(pin.getMarriageId())
                        .husbandName(pin.getHusbandName())
                        .wifeName(pin.getWifeName())
                        .weddingYear(pin.getWeddingYear())
                        .placeName(pin.getPlaceName())
                        .district(pin.getDistrict())
                        .state(pin.getState())
                        .latitude(pin.getLatitude())
                        .longitude(pin.getLongitude())
                        .build())
                .toList();
    }

    public void validateMarriageIntegrity(Long marriageId, MarriageRequest req) {
        Long husbandId = req.getHusbandId();
        Long wifeId = req.getWifeId();

        if (husbandId.equals(wifeId)) {
            throw new BadRequestException("Self-marriage violation: Husband and wife cannot be the same person");
        }
        if (!personRepository.existsByPersonIdAndDeletedAtIsNull(husbandId)) {
            throw new ResourceNotFoundException("Husband not found with ID: " + husbandId);
        }
        if (!personRepository.existsByPersonIdAndDeletedAtIsNull(wifeId)) {
            throw new ResourceNotFoundException("Wife not found with ID: " + wifeId);
        }
        if (req.getWeddingLocationId() != null && !locationRepository.existsById(req.getWeddingLocationId())) {
            throw new ResourceNotFoundException("Wedding location not found with ID: " + req.getWeddingLocationId());
        }
        if (req.getInLawsLocationId() != null && !locationRepository.existsById(req.getInLawsLocationId())) {
            throw new ResourceNotFoundException("In-laws location not found with ID: " + req.getInLawsLocationId());
        }

        String effectiveStatus = req.getStatus() != null ? req.getStatus().toUpperCase() : "ACTIVE";
        if ("ACTIVE".equals(effectiveStatus)) {
            if (marriageRepository.existsActiveMarriage(husbandId, wifeId, marriageId)) {
                throw new BadRequestException("An active marriage already exists between person " + husbandId + " and person " + wifeId);
            }
        }
    }

    private void assertCanModifyMarriage(Long husbandId, Long wifeId) {
        Person husband = personRepository.findByPersonIdAndDeletedAtIsNull(husbandId)
                .orElseThrow(() -> new ResourceNotFoundException("Husband not found with ID: " + husbandId));
        Person wife = personRepository.findByPersonIdAndDeletedAtIsNull(wifeId)
                .orElseThrow(() -> new ResourceNotFoundException("Wife not found with ID: " + wifeId));
        try {
            authorizationService.assertCanEditPerson(husband);
        } catch (ForbiddenException firstEx) {
            authorizationService.assertCanEditPerson(wife);
        }
    }

    private MarriageResponse toResponse(Marriage m) {
        Map<Long, Person> people = personRepository.findActiveByIds(List.of(m.getHusbandId(), m.getWifeId())).stream()
                .collect(Collectors.toMap(Person::getPersonId, p -> p));

        Set<Long> locIds = new HashSet<>();
        if (m.getWeddingLocationId() != null) locIds.add(m.getWeddingLocationId());
        if (m.getInLawsLocationId() != null) locIds.add(m.getInLawsLocationId());
        Map<Long, LocationResponse> locs = locIds.isEmpty()
                ? Collections.emptyMap()
                : locationRepository.findAllById(locIds).stream()
                .collect(Collectors.toMap(Location::getLocationId, locationService::toResponse));

        Person husband = people.get(m.getHusbandId());
        Person wife = people.get(m.getWifeId());

        return MarriageResponse.builder()
                .marriageId(m.getMarriageId())
                .husbandId(m.getHusbandId())
                .husbandName(husband != null ? husband.getFullName() : null)
                .wifeId(m.getWifeId())
                .wifeName(wife != null ? wife.getFullName() : null)
                .weddingYear(m.getWeddingYear())
                .weddingLocationId(m.getWeddingLocationId())
                .weddingLocation(m.getWeddingLocationId() != null ? locs.get(m.getWeddingLocationId()) : null)
                .inLawsLocationId(m.getInLawsLocationId())
                .inLawsLocation(m.getInLawsLocationId() != null ? locs.get(m.getInLawsLocationId()) : null)
                .status(m.getStatus())
                .createdAt(m.getCreatedAt())
                .build();
    }
}

