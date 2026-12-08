package com.wedding.weddingnetwork.service.otp;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@Profile({"local", "test"})
public class InMemoryOtpStore implements OtpStore {

    private final Map<String, OtpEntry> otpEntries = new ConcurrentHashMap<>();
    private final Map<String, SendRateEntry> sendRates = new ConcurrentHashMap<>();

    @Override
    public boolean allowOtpSend(String phoneE164) {
        Instant now = Instant.now();
        SendRateEntry updated = sendRates.compute(phoneE164, (k, existing) -> {
            if (existing == null || now.isAfter(existing.windowEnd())) {
                return new SendRateEntry(1, now.plus(SEND_WINDOW));
            }
            return new SendRateEntry(existing.count() + 1, existing.windowEnd());
        });
        return updated.count() <= MAX_SEND_PER_WINDOW;
    }

    @Override
    public void saveOtp(String phoneE164, String otpHash) {
        otpEntries.put(phoneE164, new OtpEntry(otpHash, Instant.now().plusSeconds(OTP_TTL_SECONDS), 0));
    }

    @Override
    public VerifyResult verifyOtp(String phoneE164, String candidateHash) {
        OtpEntry entry = otpEntries.get(phoneE164);
        if (entry == null || Instant.now().isAfter(entry.expiresAt())) {
            otpEntries.remove(phoneE164);
            return VerifyResult.EXPIRED_OR_NOT_FOUND;
        }
        if (entry.attempts() >= MAX_ATTEMPTS) {
            otpEntries.remove(phoneE164);
            return VerifyResult.TOO_MANY_ATTEMPTS;
        }
        if (entry.otpHash().equals(candidateHash)) {
            otpEntries.remove(phoneE164);
            return VerifyResult.VALID;
        }
        int nextAttempts = entry.attempts() + 1;
        if (nextAttempts >= MAX_ATTEMPTS) {
            otpEntries.remove(phoneE164);
            return VerifyResult.TOO_MANY_ATTEMPTS;
        }
        otpEntries.put(phoneE164, new OtpEntry(entry.otpHash(), entry.expiresAt(), nextAttempts));
        return VerifyResult.INVALID;
    }

    private record OtpEntry(String otpHash, Instant expiresAt, int attempts) {
    }

    private record SendRateEntry(int count, Instant windowEnd) {
    }
}

