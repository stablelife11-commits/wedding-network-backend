package com.wedding.weddingnetwork.service.notification;

import com.wedding.weddingnetwork.entity.Event;
import com.wedding.weddingnetwork.entity.Invitation;
import com.wedding.weddingnetwork.entity.Person;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "app.notifications.stub", havingValue = "false", matchIfMissing = true)
@Slf4j
public class WhatsAppCloudApiProvider implements NotificationChannelProvider {

    private final RestClient restClient;
    private final String apiUrl;
    private final String apiToken;
    private final String phoneNumberId;
    private final Bucket rateLimiter;

    public WhatsAppCloudApiProvider(
            @Value("${app.whatsapp.api-url:https://graph.facebook.com/v20.0}") String apiUrl,
            @Value("${app.whatsapp.api-token:}") String apiToken,
            @Value("${app.whatsapp.phone-number-id:}") String phoneNumberId) {
        this.apiUrl = apiUrl;
        this.apiToken = apiToken;
        this.phoneNumberId = phoneNumberId;
        this.restClient = RestClient.builder().build();
        this.rateLimiter = Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(50).refillGreedy(50, Duration.ofSeconds(1)).build())
                .build();
    }

    @Override
    public boolean supports(String channel) {
        return "WHATSAPP".equalsIgnoreCase(channel);
    }

    @Override
    public SendResult send(Invitation invitation, Person recipient, Event event) {
        if (apiToken == null || apiToken.isBlank() || phoneNumberId == null || phoneNumberId.isBlank()) {
            return new SendResult(false, null, "WhatsApp Cloud API credentials not configured");
        }
        if (recipient == null || recipient.getPhoneNumber() == null || recipient.getPhoneNumber().isBlank()) {
            return new SendResult(false, null, "Recipient phone number missing");
        }

        try {
            rateLimiter.asBlocking().consume(1);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return new SendResult(false, null, "Rate limiter interrupted");
        }

        String toPhone = recipient.getPhoneNumber().replace("+", "");
        String eventTitle = event != null ? event.getEventTitle() : "Wedding Invitation";
        String bodyText = String.format(
                "Namaste %s! You are cordially invited to %s. RSVP token: %s",
                recipient.getFullName(), eventTitle, invitation.getRsvpToken());

        try {
            Map<String, Object> payload = Map.of(
                    "messaging_product", "whatsapp",
                    "to", toPhone,
                    "type", "text",
                    "text", Map.of("body", bodyText)
            );

            Map<String, Object> response = restClient.post()
                    .uri(apiUrl + "/" + phoneNumberId + "/messages")
                    .header("Authorization", "Bearer " + apiToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});

            String messageId = extractMessageId(response);
            return new SendResult(true, messageId, null);
        } catch (Exception ex) {
            log.warn("WhatsApp send failed for invitationId={}: {}", invitation.getInvitationId(), ex.getMessage());
            return new SendResult(false, null, ex.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private String extractMessageId(Map<String, Object> response) {
        if (response == null) {
            return null;
        }
        Object messagesObj = response.get("messages");
        if (messagesObj instanceof List<?> list && !list.isEmpty() && list.getFirst() instanceof Map<?, ?> first) {
            Object id = first.get("id");
            return id != null ? id.toString() : null;
        }
        return null;
    }
}

