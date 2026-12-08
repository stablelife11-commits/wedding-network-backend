package com.wedding.weddingnetwork.service;

import com.wedding.weddingnetwork.config.DatabasePlatformDetector;
import com.wedding.weddingnetwork.dto.*;
import com.wedding.weddingnetwork.entity.Person;
import com.wedding.weddingnetwork.exception.BadRequestException;
import com.wedding.weddingnetwork.exception.ResourceNotFoundException;
import com.wedding.weddingnetwork.repository.FamilyHubRepository;
import com.wedding.weddingnetwork.repository.LocationRepository;
import com.wedding.weddingnetwork.repository.PersonRepository;
import com.wedding.weddingnetwork.security.AuthenticatedUser;
import com.wedding.weddingnetwork.security.AuthorizationService;
import com.wedding.weddingnetwork.util.PhoneNumberUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class PersonService {

    private final PersonRepository personRepository;
    private final FamilyHubRepository familyHubRepository;
    private final LocationRepository locationRepository;
    private final PersonAddressService personAddressService;
    private final AuthorizationService authorizationService;
    private final DatabasePlatformDetector databasePlatformDetector;

    @Transactional(readOnly = true)
    public Person getActiveEntity(Long personId) {
        return personRepository.findByPersonIdAndDeletedAtIsNull(personId)
                .orElseThrow(() -> new ResourceNotFoundException("Person not found with ID: " + personId));
    }

    @Transactional(readOnly = true)
    public PersonResponse getPersonById(Long personId) {
        Person person = getActiveEntity(personId);
        List<PersonAddressResponse> addresses = personAddressService.getAddressesForPerson(personId);
        return toResponse(person, addresses, authorizationService.getCurrentUserOrNull());
    }

    @Transactional(readOnly = true)
    public PageResponse<PersonResponse> getAllPersons(int page, int size) {
        int validPage = Math.max(page, 0);
        int validSize = (size <= 0) ? 20 : Math.min(size, 100);
        Pageable pageable = PageRequest.of(validPage, validSize, Sort.by("personId").ascending());
        Page<Person> personPage = personRepository.findByDeletedAtIsNull(pageable);

        List<Long> ids = personPage.getContent().stream().map(Person::getPersonId).toList();
        Map<Long, List<PersonAddressResponse>> addrMap = personAddressService.getAddressMapForPersons(ids);
        AuthenticatedUser viewer = authorizationService.getCurrentUserOrNull();

        Page<PersonResponse> mapped = personPage.map(
                p -> toResponse(p, addrMap.getOrDefault(p.getPersonId(), Collections.emptyList()), viewer));
        return PageResponse.from(mapped);
    }

    @Transactional
    public PersonResponse addPerson(PersonRequest req) {
        authorizationService.requireCurrentUser();
        validateParentingAndAncestry(null, req.getFatherId(), req.getMotherId());
        validateForeignKeys(req);

        String normalizedPhone = PhoneNumberUtil.normalizeOptionalToE164(req.getPhoneNumber());
        if (normalizedPhone != null && personRepository.findByPhoneNumberAndDeletedAtIsNull(normalizedPhone).isPresent()) {
            throw new BadRequestException("A person with this phone number already exists.");
        }

        Person person = Person.builder()
                .fullName(req.getFullName().trim())
                .gender(req.getGender() != null ? req.getGender().toUpperCase() : null)
                .phoneNumber(normalizedPhone)
                .whatsappOptIn(req.getWhatsappOptIn() != null ? req.getWhatsappOptIn() : true)
                .birthYear(req.getBirthYear())
                .isAlive(req.getIsAlive() != null ? req.getIsAlive() : true)
                .fatherId(req.getFatherId())
                .motherId(req.getMotherId())
                .hubId(req.getHubId())
                .nativeLocationId(req.getNativeLocationId())
                .currentLocationId(req.getCurrentLocationId())
                .build();

        Person saved = personRepository.save(person);
        return toResponse(saved, Collections.emptyList(), authorizationService.getCurrentUserOrNull());
    }

    @Transactional
    public PersonResponse updatePerson(Long personId, PersonRequest req) {
        Person person = getActiveEntity(personId);
        authorizationService.assertCanEditPerson(person);
        validateParentingAndAncestry(personId, req.getFatherId(), req.getMotherId());
        validateForeignKeys(req);

        String normalizedPhone = PhoneNumberUtil.normalizeOptionalToE164(req.getPhoneNumber());
        if (normalizedPhone != null) {
            Optional<Person> existing = personRepository.findByPhoneNumberAndDeletedAtIsNull(normalizedPhone);
            if (existing.isPresent() && !existing.get().getPersonId().equals(personId)) {
                throw new BadRequestException("A person with this phone number already exists.");
            }
        }

        person.setFullName(req.getFullName().trim());
        if (req.getGender() != null) {
            person.setGender(req.getGender().toUpperCase());
        }
        person.setPhoneNumber(normalizedPhone);
        if (req.getWhatsappOptIn() != null) {
            person.setWhatsappOptIn(req.getWhatsappOptIn());
        }
        person.setBirthYear(req.getBirthYear());
        if (req.getIsAlive() != null) {
            person.setIsAlive(req.getIsAlive());
        }
        person.setFatherId(req.getFatherId());
        person.setMotherId(req.getMotherId());
        person.setHubId(req.getHubId());
        person.setNativeLocationId(req.getNativeLocationId());
        person.setCurrentLocationId(req.getCurrentLocationId());

        Person saved = personRepository.save(person);
        List<PersonAddressResponse> addresses = personAddressService.getAddressesForPerson(personId);
        return toResponse(saved, addresses, authorizationService.getCurrentUserOrNull());
    }

    @Transactional
    public void softDeletePerson(Long personId) {
        Person person = getActiveEntity(personId);
        authorizationService.assertCanEditPerson(person);
        person.setDeletedAt(LocalDateTime.now());
        personRepository.save(person);
    }

    @Transactional(readOnly = true)
    public PageResponse<PersonSearchResponse> searchPersons(
            String name, String district, String village, String pincode, String addressScope, int page, int size) {
        int validPage = Math.max(page, 0);
        int validSize = (size <= 0) ? 25 : Math.min(size, 100);
        int offset = validPage * validSize;

        String cleanName = trimToNull(name);
        String cleanDistrict = trimToNull(district);
        String cleanVillage = trimToNull(village);
        String cleanPincode = trimToNull(pincode);
        String scope = "CURRENT".equalsIgnoreCase(addressScope) ? "CURRENT" : "NATIVE";

        List<PersonRepository.PersonSearchResult> rows;
        long total;

        if (cleanName != null && cleanName.length() >= 3 && databasePlatformDetector.isMySql()) {
            String booleanQuery = buildBooleanFulltextQuery(cleanName);
            if (!booleanQuery.isEmpty()) {
                rows = personRepository.searchPersonsFulltext(
                        booleanQuery, cleanDistrict, cleanVillage, cleanPincode, scope, validSize, offset);
                total = personRepository.countSearchPersonsFulltext(
                        booleanQuery, cleanDistrict, cleanVillage, cleanPincode, scope);
            } else {
                rows = personRepository.searchPersonsPrefix(
                        cleanName, cleanDistrict, cleanVillage, cleanPincode, scope, validSize, offset);
                total = personRepository.countSearchPersonsPrefix(
                        cleanName, cleanDistrict, cleanVillage, cleanPincode, scope);
            }
        } else {
            rows = personRepository.searchPersonsPrefix(
                    cleanName, cleanDistrict, cleanVillage, cleanPincode, scope, validSize, offset);
            total = personRepository.countSearchPersonsPrefix(
                    cleanName, cleanDistrict, cleanVillage, cleanPincode, scope);
        }

        AuthenticatedUser viewer = authorizationService.getCurrentUserOrNull();
        boolean isAdmin = authorizationService.isSuperAdmin(viewer);

        List<PersonSearchResponse> content = rows.stream()
                .map(r -> {
                    String phone = r.getPhoneNumber();
                    boolean isSelf = viewer != null && Objects.equals(viewer.personId(), r.getPersonId());
                    String safePhone = (isAdmin || isSelf) ? phone : PhoneNumberUtil.maskPhone(phone);
                    return PersonSearchResponse.builder()
                            .personId(r.getPersonId())
                            .fullName(r.getFullName())
                            .phoneNumber(safePhone)
                            .birthYear(r.getBirthYear())
                            .gender(r.getGender())
                            .villageCity(r.getVillageCity())
                            .tehsil(r.getTehsil())
                            .district(r.getDistrict())
                            .state(r.getState())
                            .pincode(r.getPincode())
                            .placeName(r.getPlaceName())
                            .build();
                })
                .toList();

        return PageResponse.of(content, validPage, validSize, total);
    }

    public void validateParentingAndAncestry(Long personId, Long fatherId, Long motherId) {
        if (fatherId != null) {
            if (personId != null && personId.equals(fatherId)) {
                throw new BadRequestException("Self-parenting violation: Person cannot be their own father");
            }
            Person father = personRepository.findByPersonIdAndDeletedAtIsNull(fatherId)
                    .orElseThrow(() -> new ResourceNotFoundException("Father not found with ID: " + fatherId));
            if (father.getGender() != null && !"MALE".equalsIgnoreCase(father.getGender())) {
                throw new BadRequestException("Father must have MALE gender");
            }
        }

        if (motherId != null) {
            if (personId != null && personId.equals(motherId)) {
                throw new BadRequestException("Self-parenting violation: Person cannot be their own mother");
            }
            Person mother = personRepository.findByPersonIdAndDeletedAtIsNull(motherId)
                    .orElseThrow(() -> new ResourceNotFoundException("Mother not found with ID: " + motherId));
            if (mother.getGender() != null && !"FEMALE".equalsIgnoreCase(mother.getGender())) {
                throw new BadRequestException("Mother must have FEMALE gender");
            }
        }

        if (personId != null && (fatherId != null || motherId != null)) {
            long circularCount = personRepository.countCircularAncestorMatches(
                    personId,
                    fatherId != null ? fatherId : -1L,
                    motherId != null ? motherId : -1L
            );
            if (circularCount > 0) {
                throw new BadRequestException("Circular ancestry detected: Person " + personId + " cannot be an ancestor of themselves");
            }
        }
    }

    public PersonResponse toResponse(Person p, List<PersonAddressResponse> addresses, AuthenticatedUser viewer) {
        if (p == null) {
            return null;
        }
        String phone = authorizationService.canViewUnmaskedPhone(viewer, p)
                ? p.getPhoneNumber()
                : PhoneNumberUtil.maskPhone(p.getPhoneNumber());

        return PersonResponse.builder()
                .personId(p.getPersonId())
                .fullName(p.getFullName())
                .gender(p.getGender())
                .phoneNumber(phone)
                .whatsappOptIn(p.getWhatsappOptIn())
                .birthYear(p.getBirthYear())
                .isAlive(p.getIsAlive())
                .fatherId(p.getFatherId())
                .motherId(p.getMotherId())
                .hubId(p.getHubId())
                .siblingGroupId(p.getSiblingGroupId())
                .nativeLocationId(p.getNativeLocationId())
                .currentLocationId(p.getCurrentLocationId())
                .addresses(addresses)
                .createdAt(p.getCreatedAt())
                .build();
    }

    private void validateForeignKeys(PersonRequest req) {
        if (req.getHubId() != null && !familyHubRepository.existsByHubIdAndDeletedAtIsNull(req.getHubId())) {
            throw new ResourceNotFoundException("FamilyHub not found with ID: " + req.getHubId());
        }
        if (req.getNativeLocationId() != null && !locationRepository.existsById(req.getNativeLocationId())) {
            throw new ResourceNotFoundException("Native location not found with ID: " + req.getNativeLocationId());
        }
        if (req.getCurrentLocationId() != null && !locationRepository.existsById(req.getCurrentLocationId())) {
            throw new ResourceNotFoundException("Current location not found with ID: " + req.getCurrentLocationId());
        }
    }

    private String buildBooleanFulltextQuery(String rawName) {
        String sanitized = rawName.replaceAll("[^\\p{L}\\p{N}\\s]", " ").trim();
        if (sanitized.isEmpty()) {
            return "";
        }
        String[] tokens = sanitized.split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String token : tokens) {
            if (!token.isEmpty()) {
                if (!sb.isEmpty()) {
                    sb.append(' ');
                }
                sb.append('+').append(token).append('*');
            }
        }
        return sb.toString();
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

