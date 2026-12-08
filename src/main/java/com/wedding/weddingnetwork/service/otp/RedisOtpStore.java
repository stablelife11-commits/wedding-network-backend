package com.wedding.weddingnetwork.service.otp;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
@Profile("!local & !test")
@RequiredArgsConstructor
public class RedisOtpStore implements OtpStore {

    private static final String OTP_PREFIX = "otp:code:";
    private static final String ATTEMPT_PREFIX = "otp:attempts:";
    private static final String RATE_PREFIX = "otp:rate:";

    private final StringRedisTemplate redisTemplate;

    @Override
    public boolean allowOtpSend(String phoneE164) {
        String key = RATE_PREFIX + phoneE164;
        Long count = redisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            redisTemplate.expire(key, SEND_WINDOW);
        }
        return count != null && count <= MAX_SEND_PER_WINDOW;
    }

    @Override
    public void saveOtp(String phoneE164, String otpHash) {
        Duration ttl = Duration.ofSeconds(OTP_TTL_SECONDS);
        redisTemplate.opsForValue().set(OTP_PREFIX + phoneE164, otpHash, ttl);
        redisTemplate.opsForValue().set(ATTEMPT_PREFIX + phoneE164, "0", ttl);
    }

    @Override
    public VerifyResult verifyOtp(String phoneE164, String candidateHash) {
        String codeKey = OTP_PREFIX + phoneE164;
        String attemptKey = ATTEMPT_PREFIX + phoneE164;

        String storedHash = redisTemplate.opsForValue().get(codeKey);
        if (storedHash == null) {
            redisTemplate.delete(attemptKey);
            return VerifyResult.EXPIRED_OR_NOT_FOUND;
        }

        if (storedHash.equals(candidateHash)) {
            redisTemplate.delete(codeKey);
            redisTemplate.delete(attemptKey);
            return VerifyResult.VALID;
        }

        Long attempts = redisTemplate.opsForValue().increment(attemptKey);
        if (attempts != null && attempts >= MAX_ATTEMPTS) {
            redisTemplate.delete(codeKey);
            redisTemplate.delete(attemptKey);
            return VerifyResult.TOO_MANY_ATTEMPTS;
        }
        return VerifyResult.INVALID;
    }
}

