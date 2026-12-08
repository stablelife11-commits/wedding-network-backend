package com.wedding.weddingnetwork.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FcmTokenRequest {
    @NotBlank(message = "FCM token is required")
    private String fcmToken;

    @Pattern(regexp = "^(ANDROID|IOS|WEB)$", message = "Platform must be ANDROID, IOS, or WEB")
    private String platform;
}

