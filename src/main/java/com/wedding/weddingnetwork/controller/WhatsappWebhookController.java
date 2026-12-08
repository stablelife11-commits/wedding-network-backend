package com.wedding.weddingnetwork.controller;

import com.wedding.weddingnetwork.service.InvitationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/webhooks")
@RequiredArgsConstructor
public class WhatsappWebhookController {

    private final InvitationService invitationService;

    @PostMapping("/whatsapp")
    public ResponseEntity<Map<String, String>> receiveWhatsappCallback(
            @RequestBody String rawPayload,
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String signature) {
        invitationService.processWhatsappWebhook(rawPayload, signature);
        return ResponseEntity.ok(Map.of("status", "PROCESSED"));
    }
}

