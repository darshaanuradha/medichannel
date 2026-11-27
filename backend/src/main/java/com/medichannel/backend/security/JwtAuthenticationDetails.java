package com.medichannel.backend.security;

import java.time.Instant;

public record JwtAuthenticationDetails(String jti, Instant expiresAt) {
}
