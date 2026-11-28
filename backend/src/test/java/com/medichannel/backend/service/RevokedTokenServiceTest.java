package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.repository.RevokedTokenRepository;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

class RevokedTokenServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-28T00:00:00Z");
    private static final String JTI = "synthetic-token-id";

    private RevokedTokenRepository revokedTokenRepository;
    private RevokedTokenService revokedTokenService;

    @BeforeEach
    void setUp() {
        revokedTokenRepository = mock(RevokedTokenRepository.class);
        revokedTokenService = new RevokedTokenService(
                revokedTokenRepository,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void recordsOnlyTokenIdAndItsExpiry() {
        Instant expiresAt = NOW.plusSeconds(900);

        revokedTokenService.revoke(JTI, expiresAt);

        verify(revokedTokenRepository).insertIfAbsent(
                JTI,
                OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC),
                OffsetDateTime.ofInstant(expiresAt, ZoneOffset.UTC));
    }

    @Test
    void duplicateRevocationRequestsAreSafe() {
        Instant expiresAt = NOW.plusSeconds(900);
        when(revokedTokenRepository.insertIfAbsent(
                        JTI,
                        OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC),
                        OffsetDateTime.ofInstant(expiresAt, ZoneOffset.UTC)))
                .thenReturn(1, 0);

        revokedTokenService.revoke(JTI, expiresAt);
        revokedTokenService.revoke(JTI, expiresAt);

        verify(revokedTokenRepository, times(2))
                .insertIfAbsent(
                        JTI,
                        OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC),
                        OffsetDateTime.ofInstant(expiresAt, ZoneOffset.UTC));
    }

    @Test
    void checksRevocationByTokenId() {
        when(revokedTokenRepository.existsById(JTI)).thenReturn(true);

        assertTrue(revokedTokenService.isRevoked(JTI));
    }

    @Test
    void rejectsMissingOrOversizedTokenIds() {
        assertThrows(IllegalArgumentException.class, () -> revokedTokenService.isRevoked(" "));
        assertThrows(
                IllegalArgumentException.class,
                () -> revokedTokenService.isRevoked("x".repeat(129)));
    }

    @Test
    void wrapsRevocationWritesAndReadChecksInTransactions() throws Exception {
        Method writeMethod = RevokedTokenService.class.getMethod(
                "revoke", String.class, Instant.class);
        Method readMethod = RevokedTokenService.class.getMethod("isRevoked", String.class);
        Transactional writeTransaction = writeMethod.getAnnotation(Transactional.class);
        Transactional readTransaction = readMethod.getAnnotation(Transactional.class);

        assertNotNull(writeTransaction);
        assertFalse(writeTransaction.readOnly());
        assertNotNull(readTransaction);
        assertTrue(readTransaction.readOnly());
    }

    @Test
    void springUsesTheRequiredProductionConstructor() throws Exception {
        var productionConstructor = RevokedTokenService.class.getConstructor(
                RevokedTokenRepository.class);

        assertNotNull(productionConstructor.getAnnotation(Autowired.class));
        assertThrows(
                NoSuchMethodException.class,
                () -> RevokedTokenService.class.getConstructor());
    }
}
