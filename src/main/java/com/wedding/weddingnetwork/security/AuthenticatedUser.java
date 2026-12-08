package com.wedding.weddingnetwork.security;

public record AuthenticatedUser(
        Long accountId,
        Long personId,
        String phoneE164,
        String role,
        Long hubId
) {
}

