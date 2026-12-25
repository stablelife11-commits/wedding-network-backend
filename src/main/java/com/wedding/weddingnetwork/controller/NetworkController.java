package com.wedding.weddingnetwork.controller;

import com.wedding.weddingnetwork.dto.*;
import com.wedding.weddingnetwork.service.FamilyGraphService;
import com.wedding.weddingnetwork.service.LocationService;
import com.wedding.weddingnetwork.service.MarriageService;
import com.wedding.weddingnetwork.service.PersonAddressService;
import com.wedding.weddingnetwork.service.PersonService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/network")
@RequiredArgsConstructor
public class NetworkController {

    private final PersonService personService;
    private final LocationService locationService;
    private final MarriageService marriageService;
    private final FamilyGraphService familyGraphService;
    private final PersonAddressService personAddressService;

    // --- Family Tree & Visualizations ---

    @GetMapping("/tree/{personId}")
    public ResponseEntity<TreeNodeResponse> getPersonTree(@PathVariable("personId") Long personId) {
        return ResponseEntity.ok(familyGraphService.getPersonTree(personId));
    }

    @PostMapping("/person/{personId}/relative")
    public ResponseEntity<TreeNodeResponse> linkOrCreateRelative(
            @PathVariable("personId") Long personId,
            @Valid @RequestBody LinkRelativeRequest request) {
        return ResponseEntity.ok(familyGraphService.linkOrCreateRelative(personId, request));
    }

    @GetMapping("/map/marriages")
    public ResponseEntity<List<MarriagePinResponse>> getMarriagesInBounds(
            @RequestParam("minLat") BigDecimal minLat,
            @RequestParam("maxLat") BigDecimal maxLat,
            @RequestParam("minLng") BigDecimal minLng,
            @RequestParam("maxLng") BigDecimal maxLng) {
        return ResponseEntity.ok(marriageService.getMarriagesInBounds(minLat, maxLat, minLng, maxLng));
    }

    @GetMapping("/relation")
    public ResponseEntity<RelationPathResponse> findRelation(
            @RequestParam("fromId") Long fromId,
            @RequestParam("toId") Long toId) {
        return ResponseEntity.ok(familyGraphService.findRelationPath(fromId, toId));
    }

    // --- Person Endpoints ---

    @GetMapping("/persons")
    public ResponseEntity<PageResponse<PersonResponse>> getAllPersons(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(personService.getAllPersons(page, size));
    }

    @GetMapping("/person/{id}")
    public ResponseEntity<PersonResponse> getPersonById(@PathVariable("id") Long id) {
        return ResponseEntity.ok(personService.getPersonById(id));
    }

    @PostMapping("/person")
    public ResponseEntity<PersonResponse> addPerson(@Valid @RequestBody PersonRequest request) {
        return new ResponseEntity<>(personService.addPerson(request), HttpStatus.CREATED);
    }

    @PutMapping("/person/{id}")
    public ResponseEntity<PersonResponse> updatePerson(
            @PathVariable("id") Long id,
            @Valid @RequestBody PersonRequest request) {
        return ResponseEntity.ok(personService.updatePerson(id, request));
    }

    @DeleteMapping("/person/{id}")
    public ResponseEntity<Map<String, String>> deletePerson(@PathVariable("id") Long id) {
        personService.softDeletePerson(id);
        return ResponseEntity.ok(Map.of(
                "status", "DELETED",
                "message", "Person with ID " + id + " has been soft-deleted"
        ));
    }

    @GetMapping("/persons/search")
    public ResponseEntity<PageResponse<PersonSearchResponse>> searchPersons(
            @RequestParam(value = "name", required = false) String name,
            @RequestParam(value = "district", required = false) String district,
            @RequestParam(value = "village", required = false) String village,
            @RequestParam(value = "pincode", required = false) String pincode,
            @RequestParam(value = "addressScope", defaultValue = "NATIVE") String addressScope,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "25") int size) {
        return ResponseEntity.ok(
                personService.searchPersons(name, district, village, pincode, addressScope, page, size));
    }

    // --- Person Indian Address Endpoints ---

    @GetMapping("/person/{personId}/addresses")
    public ResponseEntity<List<PersonAddressResponse>> getPersonAddresses(@PathVariable("personId") Long personId) {
        return ResponseEntity.ok(personAddressService.getAddressesForPerson(personId));
    }

    @PostMapping("/person/{personId}/addresses")
    public ResponseEntity<PersonAddressResponse> addPersonAddress(
            @PathVariable("personId") Long personId,
            @Valid @RequestBody PersonAddressRequest request) {
        return new ResponseEntity<>(personAddressService.addAddress(personId, request), HttpStatus.CREATED);
    }

    @PutMapping("/person/{personId}/addresses/{addressId}")
    public ResponseEntity<PersonAddressResponse> updatePersonAddress(
            @PathVariable("personId") Long personId,
            @PathVariable("addressId") Long addressId,
            @Valid @RequestBody PersonAddressRequest request) {
        return ResponseEntity.ok(personAddressService.updateAddress(personId, addressId, request));
    }

    @DeleteMapping("/person/{personId}/addresses/{addressId}")
    public ResponseEntity<Map<String, String>> deletePersonAddress(
            @PathVariable("personId") Long personId,
            @PathVariable("addressId") Long addressId) {
        personAddressService.deleteAddress(personId, addressId);
        return ResponseEntity.ok(Map.of(
                "status", "DELETED",
                "message", "Address with ID " + addressId + " has been removed"
        ));
    }

    // --- Location & PIN Lookup Endpoints ---

    @GetMapping("/locations")
    public ResponseEntity<PageResponse<LocationResponse>> getAllLocations(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(locationService.getAllLocations(page, size));
    }

    @GetMapping("/locations/dropdown-options")
public ResponseEntity<LocationDropdownOptionsResponse> getLocationDropdownOptions(
        @RequestParam(value = "district", required = false) String district,
        @RequestParam(value = "tehsil", required = false) String tehsil,
        @RequestParam(value = "postOffice", required = false) String postOffice) {
    return ResponseEntity.ok(locationService.getDropdownOptions(district, tehsil, postOffice));
}

    @GetMapping("/location/{id}")
    public ResponseEntity<LocationResponse> getLocationById(@PathVariable("id") Long id) {
        return ResponseEntity.ok(locationService.getLocationById(id));
    }

    @PostMapping("/location")
    public ResponseEntity<LocationResponse> addLocation(@Valid @RequestBody LocationRequest request) {
        return new ResponseEntity<>(locationService.addLocation(request), HttpStatus.CREATED);
    }

    @PutMapping("/location/{id}")
    public ResponseEntity<LocationResponse> updateLocation(
            @PathVariable("id") Long id,
            @Valid @RequestBody LocationRequest request) {
        return ResponseEntity.ok(locationService.updateLocation(id, request));
    }

    @GetMapping("/locations/suggest")
    public ResponseEntity<List<LocationResponse>> suggestLocations(
            @RequestParam(value = "state", required = false) String state,
            @RequestParam(value = "district", required = false) String district,
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "limit", defaultValue = "20") int limit) {
        return ResponseEntity.ok(locationService.suggestLocations(state, district, q, limit));
    }

    @GetMapping("/locations/pincode/{pincode}")
    public ResponseEntity<PincodeLookupResponse> lookupPincode(@PathVariable("pincode") String pincode) {
        return ResponseEntity.ok(locationService.lookupByPincode(pincode));
    }

    // --- Marriage Endpoints ---

    @GetMapping("/marriage/{id}")
    public ResponseEntity<MarriageResponse> getMarriageById(@PathVariable("id") Long id) {
        return ResponseEntity.ok(marriageService.getMarriageById(id));
    }

    @PostMapping("/marriage")
    public ResponseEntity<MarriageResponse> addMarriage(@Valid @RequestBody MarriageRequest request) {
        return new ResponseEntity<>(marriageService.addMarriage(request), HttpStatus.CREATED);
    }

    @PutMapping("/marriage/{id}")
    public ResponseEntity<MarriageResponse> updateMarriage(
            @PathVariable("id") Long id,
            @Valid @RequestBody MarriageRequest request) {
        return ResponseEntity.ok(marriageService.updateMarriage(id, request));
    }

    @DeleteMapping("/marriage/{id}")
    public ResponseEntity<Map<String, String>> deleteMarriage(@PathVariable("id") Long id) {
        marriageService.deleteMarriage(id);
        return ResponseEntity.ok(Map.of(
                "status", "DELETED",
                "message", "Marriage with ID " + id + " has been successfully removed"
        ));
    }
}
