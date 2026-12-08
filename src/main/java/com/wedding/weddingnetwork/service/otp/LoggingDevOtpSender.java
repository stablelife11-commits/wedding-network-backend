package com.wedding.weddingnetwork.service.otp;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile({"local", "test"})
@Slf4j
public class LoggingDevOtpSender implements OtpSender {

    @Override
    public void sendOtp(String phoneE164, String otpCode) {
        log.info("[DEV-OTP] Sending OTP to {} -> code={}", phoneE164, otpCode);
    }
}

