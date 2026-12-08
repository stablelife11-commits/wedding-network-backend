package com.wedding.weddingnetwork.service.otp;

public interface OtpSender {
    void sendOtp(String phoneE164, String otpCode);
}

