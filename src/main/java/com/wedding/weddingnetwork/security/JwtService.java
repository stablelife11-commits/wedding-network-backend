package com.wedding.weddingnetwork.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Map;

@Service
public class JwtService {

    public static final String TOKEN_TYPE_ACCESS = "ACCESS";
    public static final String TOKEN_TYPE_REG_ONLY = "REG_ONLY";

    private final String jwtSecret;
    private final long accessTtlMinutes;
    private SecretKey signingKey;

    public JwtService(
            @Value("${app.jwt.secret}") String jwtSecret,
            @Value("${app.jwt.access-ttl-minutes:30}") long accessTtlMinutes) {
        this.jwtSecret = jwtSecret;
        this.accessTtlMinutes = accessTtlMinutes;
    }

    @PostConstruct
    public void init() {
        if (jwtSecret == null || jwtSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("app.jwt.secret (JWT_SECRET) must be configured and at least 32 bytes long");
        }
        this.signingKey = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
    }

    public String generateAccessToken(Long accountId, Long personId, String phoneE164, String role, Long hubId) {
        Instant now = Instant.now();
        Instant expiry = now.plus(accessTtlMinutes, ChronoUnit.MINUTES);

        var builder = Jwts.builder()
                .subject(String.valueOf(accountId))
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .claim("tokenType", TOKEN_TYPE_ACCESS)
                .claim("personId", personId)
                .claim("phone", phoneE164)
                .claim("role", role);

        if (hubId != null) {
            builder.claim("hubId", hubId);
        }

        return builder.signWith(signingKey).compact();
    }

    public String generateRegistrationToken(String phoneE164) {
        Instant now = Instant.now();
        Instant expiry = now.plus(15, ChronoUnit.MINUTES);

        return Jwts.builder()
                .subject(phoneE164)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .claims(Map.of("tokenType", TOKEN_TYPE_REG_ONLY, "phone", phoneE164))
                .signWith(signingKey)
                .compact();
    }

    public Claims parseAndValidateAccessToken(String token) {
        Claims claims = parseClaims(token);
        String tokenType = claims.get("tokenType", String.class);
        if (!TOKEN_TYPE_ACCESS.equals(tokenType)) {
            throw new JwtException("Invalid access token type");
        }
        return claims;
    }

    public String parseAndValidateRegistrationPhone(String registrationToken) {
        Claims claims = parseClaims(registrationToken);
        String tokenType = claims.get("tokenType", String.class);
        if (!TOKEN_TYPE_REG_ONLY.equals(tokenType)) {
            throw new JwtException("Invalid registration token type");
        }
        return claims.getSubject();
    }

    public long getAccessTtlSeconds() {
        return accessTtlMinutes * 60L;
    }

    private Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}

