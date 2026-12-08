package com.wedding.weddingnetwork.service;

import com.wedding.weddingnetwork.dto.LocationResponse;
import com.wedding.weddingnetwork.dto.PersonAddressRequest;
import com.wedding.weddingnetwork.dto.PersonAddressResponse;
import com.wedding.weddingnetwork.entity.Location;
import com.wedding.weddingnetwork.entity.Person;
import com.wedding.weddingnetwork.entity.PersonAddress;
import com.wedding.weddingnetwork.exception.BadRequestException;
import com.wedding.weddingnetwork.exception.ResourceNotFoundException;
import com.wedding.weddingnetwork.repository.LocationRepository;
import com.wedding.weddingnetwork.repository.PersonAddressRepository;
import com.wedding.weddingnetwork.repository.PersonRepository;
import com.wedding.weddingnetwork.security.AuthorizationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PersonAddressService {

    private final PersonAddressRepository personAddressRepository;
    private final PersonRepository personRepository;
    private final LocationRepository locationRepository;
    private final LocationService locationService;
    private final AuthorizationService authorizationService;

    @Transactional(readOnly = true)
    public List<PersonAddressResponse> getAddressesForPerson(Long personId) {
        if (!personRepository.existsByPersonIdAndDeletedAtIsNull(personId)) {
            throw new ResourceNotFoundException("Person not found with ID: " + personId);
        }
        List<PersonAddress> addresses = personAddressRepository.findByPersonIdOrderByIsPrimaryDescAddressIdAsc(personId);
        return hydrateAddresses(addresses);
    }

    @Transactional(readOnly = true)
    public Map<Long, List<PersonAddressResponse>> getAddressMapForPersons(Collection<Long> personIds) {
        if (personIds == null || personIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<PersonAddress> all = personAddressRepository.findByPersonIdIn(personIds);
        List<PersonAddressResponse> hydrated = hydrateAddresses(all);
        return hydrated.stream().collect(Collectors.groupingBy(PersonAddressResponse::getPersonId));
    }

    @Transactional
    public PersonAddressResponse addAddress(Long personId, PersonAddressRequest req) {
        Person person = personRepository.findByPersonIdAndDeletedAtIsNull(personId)
                .orElseThrow(() -> new ResourceNotFoundException("Person not found with ID: " + personId));
        authorizationService.assertCanEditPerson(person);

        Location location = resolveLocation(req);
        String addressType = req.getAddressType().toUpperCase().trim();
        boolean isPrimary = req.getIsPrimary() == null || Boolean.TRUE.equals(req.getIsPrimary());

        if (isPrimary) {
            personAddressRepository.clearPrimaryForType(personId, addressType);
        }

        PersonAddress saved = personAddressRepository.save(PersonAddress.builder()
                .personId(personId)
                .locationId(location.getLocationId())
                .addressType(addressType)
                .streetAddress(trimToNull(req.getStreetAddress()))
                .isPrimary(isPrimary)
                .build());

        syncPersonPrimaryLocation(person, addressType, location.getLocationId(), isPrimary);
        return toResponse(saved, locationService.toResponse(location));
    }

    @Transactional
    public PersonAddressResponse updateAddress(Long personId, Long addressId, PersonAddressRequest req) {
        Person person = personRepository.findByPersonIdAndDeletedAtIsNull(personId)
                .orElseThrow(() -> new ResourceNotFoundException("Person not found with ID: " + personId));
        authorizationService.assertCanEditPerson(person);

        PersonAddress address = personAddressRepository.findByAddressIdAndPersonId(addressId, personId)
                .orElseThrow(() -> new ResourceNotFoundException("Address not found with ID: " + addressId));

        Location location = resolveLocation(req);
        String addressType = req.getAddressType().toUpperCase().trim();
        boolean isPrimary = req.getIsPrimary() == null ? Boolean.TRUE.equals(address.getIsPrimary()) : req.getIsPrimary();

        if (isPrimary) {
            personAddressRepository.clearPrimaryForType(personId, addressType);
        }

        address.setAddressType(addressType);
        address.setLocationId(location.getLocationId());
        address.setStreetAddress(trimToNull(req.getStreetAddress()));
        address.setIsPrimary(isPrimary);

        PersonAddress saved = personAddressRepository.save(address);
        syncPersonPrimaryLocation(person, addressType, location.getLocationId(), isPrimary);
        return toResponse(saved, locationService.toResponse(location));
    }

    @Transactional
    public void deleteAddress(Long personId, Long addressId) {
        Person person = personRepository.findByPersonIdAndDeletedAtIsNull(personId)
                .orElseThrow(() -> new ResourceNotFoundException("Person not found with ID: " + personId));
        authorizationService.assertCanEditPerson(person);

        PersonAddress address = personAddressRepository.findByAddressIdAndPersonId(addressId, personId)
                .orElseThrow(() -> new ResourceNotFoundException("Address not found with ID: " + addressId));

        String deletedType = address.getAddressType();
        boolean wasPrimary = Boolean.TRUE.equals(address.getIsPrimary());
        personAddressRepository.delete(address);

        if (wasPrimary && ("NATIVE".equals(deletedType) || "CURRENT".equals(deletedType))) {
            List<PersonAddress> remaining = personAddressRepository.findByPersonIdOrderByIsPrimaryDescAddressIdAsc(personId)
                    .stream()
                    .filter(a -> deletedType.equals(a.getAddressType()))
                    .toList();
            if (!remaining.isEmpty()) {
                PersonAddress nextPrimary = remaining.getFirst();
                nextPrimary.setIsPrimary(true);
                personAddressRepository.save(nextPrimary);
                syncPersonPrimaryLocation(person, deletedType, nextPrimary.getLocationId(), true);
            } else {
                syncPersonPrimaryLocation(person, deletedType, null, true);
            }
        }
    }

    /**
     * Used during registration to persist an address without extra ownership lookup.
     */
    @Transactional
    public PersonAddress saveInitialAddress(Person person, String addressType, Location location, String streetAddress) {
        PersonAddress address = personAddressRepository.save(PersonAddress.builder()
                .personId(person.getPersonId())
                .locationId(location.getLocationId())
                .addressType(addressType)
                .streetAddress(trimToNull(streetAddress))
                .isPrimary(true)
                .build());
        syncPersonPrimaryLocation(person, addressType, location.getLocationId(), true);
        return address;
    }

    private Location resolveLocation(PersonAddressRequest req) {
        if (req.getLocationId() != null) {
            return locationService.getEntityById(req.getLocationId());
        }
        if (req.getLocation() != null) {
            return locationService.findOrCreateLocation(req.getLocation());
        }
        throw new BadRequestException("Either locationId or location details must be provided");
    }

    private void syncPersonPrimaryLocation(Person person, String addressType, Long locationId, boolean isPrimary) {
        if (!isPrimary) {
            return;
        }
        if ("NATIVE".equals(addressType)) {
            person.setNativeLocationId(locationId);
            personRepository.save(person);
        } else if ("CURRENT".equals(addressType)) {
            person.setCurrentLocationId(locationId);
            personRepository.save(person);
        }
    }

    private List<PersonAddressResponse> hydrateAddresses(List<PersonAddress> addresses) {
        if (addresses.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> locIds = addresses.stream()
                .map(PersonAddress::getLocationId)
                .collect(Collectors.toSet());
        Map<Long, LocationResponse> locMap = locationRepository.findAllById(locIds).stream()
                .collect(Collectors.toMap(Location::getLocationId, locationService::toResponse));

        return addresses.stream()
                .map(a -> toResponse(a, locMap.get(a.getLocationId())))
                .toList();
    }

    private PersonAddressResponse toResponse(PersonAddress a, LocationResponse loc) {
        return PersonAddressResponse.builder()
                .addressId(a.getAddressId())
                .personId(a.getPersonId())
                .addressType(a.getAddressType())
                .streetAddress(a.getStreetAddress())
                .isPrimary(a.getIsPrimary())
                .location(loc)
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

