package com.wedding.weddingnetwork.service.otp;

import java.time.Duration;

public interface OtpStore {
    long OTP_TTL_SECONDS = 300; // 5 minutes
    int MAX_ATTEMPTS = 5;
    int MAX_SEND_PER_WINDOW = 3;
    Duration SEND_WINDOW = Duration.ofMinutes(15);

    boolean allowOtpSend(String phoneE164);

    void saveOtp(String phoneE164, String otpHash);

    VerifyResult verifyOtp(String phoneE164, String candidateHash);

    enum VerifyResult {
        VALID,
        INVALID,
        EXPIRED_OR_NOT_FOUND,
        TOO_MANY_ATTEMPTS
    }
}

