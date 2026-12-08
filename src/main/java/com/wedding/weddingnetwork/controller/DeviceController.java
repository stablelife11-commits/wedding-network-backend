package com.wedding.weddingnetwork.controller;

import com.wedding.weddingnetwork.dto.FcmTokenRequest;
import com.wedding.weddingnetwork.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/devices")
@RequiredArgsConstructor
public class DeviceController {

    private final AuthService authService;

    @PostMapping("/fcm-token")
    public ResponseEntity<Map<String, String>> registerFcmToken(@Valid @RequestBody FcmTokenRequest request) {
        authService.registerFcmToken(request);
        return ResponseEntity.ok(Map.of("message", "FCM token registered"));
    }
}

