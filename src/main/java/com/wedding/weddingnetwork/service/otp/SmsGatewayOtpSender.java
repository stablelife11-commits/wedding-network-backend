package com.wedding.weddingnetwork.service.otp;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

@Component
@Profile("!local & !test")
@Slf4j
public class SmsGatewayOtpSender implements OtpSender {

    private final RestClient restClient;
    private final String apiUrl;
    private final String apiKey;

    public SmsGatewayOtpSender(
            @Value("${app.sms.api-url:}") String apiUrl,
            @Value("${app.sms.api-key:}") String apiKey) {
        this.apiUrl = apiUrl;
        this.apiKey = apiKey;
        this.restClient = RestClient.builder().build();
    }

    @Override
    public void sendOtp(String phoneE164, String otpCode) {
        if (apiUrl == null || apiUrl.isBlank() || apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("SMS gateway is not configured (SMS_API_URL / SMS_API_KEY)");
        }
        restClient.post()
                .uri(apiUrl)
                .header("Authorization", "Bearer " + apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "to", phoneE164,
                        "message", "Your Wedding Network verification code is " + otpCode + ". Valid for 5 minutes."
                ))
                .retrieve()
                .toBodilessEntity();
        log.info("Dispatched OTP SMS to {}", phoneE164);
    }
}

