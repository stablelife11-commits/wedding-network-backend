package com.wedding.weddingnetwork.service;

import com.wedding.weddingnetwork.dto.LocationRequest;
import com.wedding.weddingnetwork.dto.LocationResponse;
import com.wedding.weddingnetwork.dto.PageResponse;
import com.wedding.weddingnetwork.dto.PincodeLookupResponse;
import com.wedding.weddingnetwork.entity.IndiaPincodeMaster;
import com.wedding.weddingnetwork.entity.Location;
import com.wedding.weddingnetwork.exception.BadRequestException;
import com.wedding.weddingnetwork.exception.ResourceNotFoundException;
import com.wedding.weddingnetwork.repository.IndiaPincodeMasterRepository;
import com.wedding.weddingnetwork.repository.LocationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import com.wedding.weddingnetwork.dto.LocationDropdownOptionsResponse;

@Service
@RequiredArgsConstructor
@Slf4j
public class LocationService {

    private static final Pattern PINCODE_PATTERN = Pattern.compile("^[0-9]{6}$");

    private final LocationRepository locationRepository;
    private final IndiaPincodeMasterRepository pincodeMasterRepository;
    private final PlatformTransactionManager transactionManager;

    @Transactional(readOnly = true)
    public Location getEntityById(Long locationId) {
        return locationRepository.findById(locationId)
                .orElseThrow(() -> new ResourceNotFoundException("Location not found with ID: " + locationId));
    }

    @Transactional(readOnly = true)
    public LocationResponse getLocationById(Long locationId) {
        return toResponse(getEntityById(locationId));
    }

    @Transactional(readOnly = true)
    public PageResponse<LocationResponse> getAllLocations(int page, int size) {
        int validPage = Math.max(page, 0);
        int validSize = (size <= 0) ? 20 : Math.min(size, 100);
        Pageable pageable = PageRequest.of(validPage, validSize, Sort.by("locationId").ascending());
        Page<LocationResponse> mapped = locationRepository.findAll(pageable).map(this::toResponse);
        return PageResponse.from(mapped);
    }

    @Transactional
    public LocationResponse addLocation(LocationRequest req) {
        return toResponse(findOrCreateLocation(req));
    }

    @Transactional
    public LocationResponse updateLocation(Long locationId, LocationRequest req) {
        Location location = getEntityById(locationId);
        String villageCity = req.getVillageCity().trim();
        String placeName = trimToNull(req.getPlaceName());
        location.setPlaceName(placeName != null ? placeName : villageCity);
        location.setVillageCity(villageCity);
        location.setTehsil(trimToNull(req.getTehsil()));
        location.setPostOffice(trimToNull(req.getPostOffice()));
        location.setDistrict(req.getDistrict().trim());
        location.setState(req.getState().trim());
        location.setPincode(trimToNull(req.getPincode()));
        location.setLatitude(req.getLatitude());
        location.setLongitude(req.getLongitude());
        location.setGooglePlaceId(trimToNull(req.getGooglePlaceId()));

        return toResponse(locationRepository.save(location));
    }

    /**
     * Race-safe canonical find-or-create using canonical_key / google_place_id.
     */
    public Location findOrCreateLocation(LocationRequest req) {
        String state = req.getState().trim();
        String district = req.getDistrict().trim();
        String villageCity = req.getVillageCity().trim();
        String tehsil = trimToNull(req.getTehsil());
        String postOffice = trimToNull(req.getPostOffice());
        String pincode = trimToNull(req.getPincode());
        String placeName = trimToNull(req.getPlaceName());
        if (placeName == null) {
            placeName = villageCity;
        }
        String googlePlaceId = trimToNull(req.getGooglePlaceId());

        if (googlePlaceId != null) {
            Optional<Location> byPlaceId = locationRepository.findByGooglePlaceId(googlePlaceId);
            if (byPlaceId.isPresent()) {
                return byPlaceId.get();
            }
        }

        Optional<Location> existing = locationRepository.findCanonicalLocation(
                state, district, tehsil, villageCity, pincode);
        if (existing.isPresent()) {
            return existing.get();
        }

        Location candidate = Location.builder()
                .placeName(placeName)
                .villageCity(villageCity)
                .tehsil(tehsil)
                .postOffice(postOffice)
                .district(district)
                .state(state)
                .pincode(pincode)
                .latitude(req.getLatitude())
                .longitude(req.getLongitude())
                .googlePlaceId(googlePlaceId)
                .build();

        try {
            TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
            txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            Location saved = txTemplate.execute(status -> locationRepository.saveAndFlush(candidate));
            if (saved != null) {
                return saved;
            }
        } catch (DataIntegrityViolationException ex) {
            log.debug("Concurrent location insert detected for {}/{}/{}; re-fetching canonical record",
                    state, district, villageCity);
        }

        if (googlePlaceId != null) {
            Optional<Location> byPlaceId = locationRepository.findByGooglePlaceId(googlePlaceId);
            if (byPlaceId.isPresent()) {
                return byPlaceId.get();
            }
        }

        return locationRepository.findCanonicalLocation(state, district, tehsil, villageCity, pincode)
                .orElseThrow(() -> new BadRequestException("Location conflicts with an existing location record"));
    }

    @Transactional(readOnly = true)
    public List<LocationResponse> suggestLocations(String state, String district, String q, int limit) {
        int validLimit = (limit <= 0) ? 20 : Math.min(limit, 50);
        return locationRepository.suggestLocations(
                        trimToNull(state),
                        trimToNull(district),
                        trimToNull(q),
                        PageRequest.of(0, validLimit))
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public PincodeLookupResponse lookupByPincode(String pincode) {
        String cleanPin = pincode != null ? pincode.trim() : "";
        if (!PINCODE_PATTERN.matcher(cleanPin).matches()) {
            throw new BadRequestException("Pincode must be a 6-digit Indian PIN code");
        }
        List<IndiaPincodeMaster> rows = pincodeMasterRepository.findByPincodeOrderByPostOfficeAsc(cleanPin);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("No postal data found for PIN code: " + cleanPin);
        }
        IndiaPincodeMaster first = rows.getFirst();
        List<String> postOffices = rows.stream()
                .map(IndiaPincodeMaster::getPostOffice)
                .distinct()
                .toList();

        return PincodeLookupResponse.builder()
                .pincode(cleanPin)
                .state(first.getState())
                .district(first.getDistrict())
                .tehsil(first.getTehsil())
                .postOffices(postOffices)
                .latitude(first.getLatitude())
                .longitude(first.getLongitude())
                .build();
    }

    @Transactional(readOnly = true)
public LocationDropdownOptionsResponse getDropdownOptions(
        String district, String tehsil, String postOffice) {
    String cleanDistrict = trimToNull(district);
    String cleanTehsil = trimToNull(tehsil);
    String cleanPost = trimToNull(postOffice);

    return LocationDropdownOptionsResponse.builder()
            .districts(locationRepository.findDistinctDistricts())
            .tehsils(locationRepository.findDistinctTehsils(cleanDistrict))
            .postOffices(locationRepository.findDistinctPostOffices(cleanDistrict, cleanTehsil))
            .villages(locationRepository.findDistinctVillages(cleanDistrict, cleanTehsil, cleanPost))
            .build();
}

    public LocationResponse toResponse(Location loc) {
        if (loc == null) {
            return null;
        }
        return LocationResponse.builder()
                .locationId(loc.getLocationId())
                .placeName(loc.getPlaceName())
                .villageCity(loc.getVillageCity())
                .tehsil(loc.getTehsil())
                .postOffice(loc.getPostOffice())
                .district(loc.getDistrict())
                .state(loc.getState())
                .pincode(loc.getPincode())
                .latitude(loc.getLatitude())
                .longitude(loc.getLongitude())
                .googlePlaceId(loc.getGooglePlaceId())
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

