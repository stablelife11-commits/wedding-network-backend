package com.wedding.weddingnetwork.controller;

import com.wedding.weddingnetwork.dto.FamilyHubRequest;
import com.wedding.weddingnetwork.dto.FamilyHubResponse;
import com.wedding.weddingnetwork.dto.PageResponse;
import com.wedding.weddingnetwork.dto.PersonResponse;
import com.wedding.weddingnetwork.service.FamilyHubService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/families")
@RequiredArgsConstructor
public class FamilyHubController {

    private final FamilyHubService familyHubService;

    @PostMapping
    public ResponseEntity<FamilyHubResponse> createFamilyHub(@Valid @RequestBody FamilyHubRequest request) {
        return new ResponseEntity<>(familyHubService.createFamilyHub(request), HttpStatus.CREATED);
    }

    @GetMapping
    public ResponseEntity<PageResponse<FamilyHubResponse>> getFamilyHubs(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(familyHubService.getFamilyHubs(page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<FamilyHubResponse> getFamilyHubById(@PathVariable("id") Long id) {
        return ResponseEntity.ok(familyHubService.getFamilyHubById(id));
    }

    @PutMapping("/{id}")
    public ResponseEntity<FamilyHubResponse> updateFamilyHub(
            @PathVariable("id") Long id,
            @Valid @RequestBody FamilyHubRequest request) {
        return ResponseEntity.ok(familyHubService.updateFamilyHub(id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> deleteFamilyHub(@PathVariable("id") Long id) {
        familyHubService.deleteFamilyHub(id);
        return ResponseEntity.ok(Map.of(
                "status", "DELETED",
                "message", "FamilyHub with ID " + id + " has been soft-deleted"
        ));
    }

    @GetMapping("/{id}/members")
    public ResponseEntity<List<PersonResponse>> getHubMembers(@PathVariable("id") Long id) {
        return ResponseEntity.ok(familyHubService.getHubMembers(id));
    }
}
