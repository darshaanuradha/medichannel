package com.medichannel.backend.service;

import com.medichannel.backend.repository.RevokedTokenRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RevokedTokenService {

    private static final int MAX_JWT_ID_LENGTH = 128;

    private final RevokedTokenRepository revokedTokenRepository;
    private final Clock clock;

    @Autowired
    public RevokedTokenService(RevokedTokenRepository revokedTokenRepository) {
        this(revokedTokenRepository, Clock.systemUTC());
    }

    RevokedTokenService(RevokedTokenRepository revokedTokenRepository, Clock clock) {
        this.revokedTokenRepository = Objects.requireNonNull(revokedTokenRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional
    public void revoke(String jti, Instant expiresAt) {
        validateJti(jti);
        Objects.requireNonNull(expiresAt, "JWT expiry must not be null");

        revokedTokenRepository.insertIfAbsent(
                jti,
                OffsetDateTime.now(clock),
                OffsetDateTime.ofInstant(expiresAt, ZoneOffset.UTC));
    }

    @Transactional(readOnly = true)
    public boolean isRevoked(String jti) {
        validateJti(jti);
        return revokedTokenRepository.existsById(jti);
    }

    private static void validateJti(String jti) {
        if (jti == null || jti.isBlank() || jti.length() > MAX_JWT_ID_LENGTH) {
            throw new IllegalArgumentException("Invalid JWT ID");
        }
    }
}
