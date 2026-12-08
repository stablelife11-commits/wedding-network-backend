package com.wedding.weddingnetwork.security;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final boolean enabled;

    public RateLimitFilter(@Value("${app.rate-limit.enabled:true}") boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (!enabled) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();
        RateRule rule = resolveRule(path);
        if (rule == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String callerKey = resolveCallerKey(request) + ":" + rule.keyPrefix();
        Bucket bucket = buckets.computeIfAbsent(callerKey, k -> Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(rule.capacity())
                        .refillGreedy(rule.capacity(), rule.window())
                        .build())
                .build());

        if (!bucket.tryConsume(1)) {
            SecurityResponseWriter.writeError(
                    response,
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Rate limit exceeded. Please wait before retrying."
            );
            return;
        }

        filterChain.doFilter(request, response);
    }

    private RateRule resolveRule(String path) {
        if (path.startsWith("/api/auth/otp/send")) {
            return new RateRule("otp_send_ip", 10, Duration.ofMinutes(15));
        }
        if (path.startsWith("/api/auth/")) {
            return new RateRule("auth", 30, Duration.ofMinutes(1));
        }
        if (path.startsWith("/api/network/relation")) {
            return new RateRule("relation", 30, Duration.ofMinutes(1));
        }
        if (path.startsWith("/api/network/persons/search")) {
            return new RateRule("search", 60, Duration.ofMinutes(1));
        }
        if (path.startsWith("/api/invitations/dispatch/")) {
            return new RateRule("dispatch", 10, Duration.ofMinutes(1));
        }
        return null;
    }

    private String resolveCallerKey(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user) {
            return "u:" + user.accountId();
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return "ip:" + forwarded.split(",")[0].trim();
        }
        return "ip:" + request.getRemoteAddr();
    }

    private record RateRule(String keyPrefix, long capacity, Duration window) {
    }
}

