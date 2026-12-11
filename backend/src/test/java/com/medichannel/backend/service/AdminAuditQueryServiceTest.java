package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.AdminAuditEventPageResponse;
import com.medichannel.backend.dto.AdminAuditEventResponse;
import com.medichannel.backend.dto.AdminSystemOverviewResponse;
import com.medichannel.backend.entity.AuditLog;
import com.medichannel.backend.repository.AuditLogRepository;
import java.lang.reflect.Field;
import java.lang.reflect.RecordComponent;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/** AD-04: audit listing validation, paging, ordering, safe output and overview counts. */
class AdminAuditQueryServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");
    private static final OffsetDateTime NOW_OFFSET = OffsetDateTime.ofInstant(NOW, ZoneOffset.UTC);

    private AuditLogRepository auditLogRepository;
    private AdminAuditQueryService service;

    @BeforeEach
    void setUp() {
        auditLogRepository = mock(AuditLogRepository.class);
        service = new AdminAuditQueryService(auditLogRepository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @SuppressWarnings("unchecked")
    void listsNewestFirstAndMapsOnlyMetadata() throws Exception {
        AuditLog log = auditLog(5L, 1L, "STAFF_PASSWORD_RESET", 10L, NOW_OFFSET);
        when(auditLogRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenAnswer(invocation -> new PageImpl<>(List.of(log), invocation.getArgument(1), 41));

        AdminAuditEventPageResponse page = service.listEvents(2, 20, null, null, null, null, null, null);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(auditLogRepository).findAll(any(Specification.class), pageable.capture());
        assertEquals(PageRequest.of(2, 20, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))),
                pageable.getValue());
        assertEquals(41, page.totalElements());
        assertEquals(3, page.totalPages());
        assertEquals(new AdminAuditEventResponse("5", NOW_OFFSET, "1", "STAFF_PASSWORD_RESET", "USER", "10", "127.0.0.1"),
                page.items().get(0));
    }

    @Test
    @SuppressWarnings("unchecked")
    void deletedActorIsShownAsNull() throws Exception {
        AuditLog log = auditLog(6L, null, "ACCOUNT_DEACTIVATED", 10L, NOW_OFFSET);
        when(auditLogRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenAnswer(invocation -> new PageImpl<>(List.of(log), invocation.getArgument(1), 1));

        assertNull(service.listEvents(0, 20, null, null, null, null, null, null).items().get(0).actorId());
    }

    @Test
    @SuppressWarnings("unchecked")
    void everyKnownActionAndUserTargetAreAccepted() {
        when(auditLogRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenAnswer(invocation -> new PageImpl<>(List.of(), invocation.getArgument(1), 0));
        for (AdminAuditAction action : AdminAuditAction.values()) {
            service.listEvents(0, 100, action.name(), 1L, "USER", 10L,
                    NOW_OFFSET.minusDays(1), NOW_OFFSET);
        }
    }

    @ParameterizedTest
    @CsvSource({"-1,20", "0,0", "0,101"})
    @SuppressWarnings("unchecked")
    void invalidPagingIsRejected(int page, int size) {
        assertThrows(AdminAuditQueryService.InvalidAuditQueryException.class,
                () -> service.listEvents(page, size, null, null, null, null, null, null));
        verify(auditLogRepository, never()).findAll(any(Specification.class), any(Pageable.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "account_deactivated", "NOTE_VIEWED", "DROP TABLE"})
    void unknownActionIsRejected(String action) {
        assertThrows(AdminAuditQueryService.InvalidAuditQueryException.class,
                () -> service.listEvents(0, 20, action, null, null, null, null, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "user", "UNKNOWN_ENTITY", "PRESCRIPTION"})
    void unknownTargetTypeIsRejected(String targetType) {
        assertThrows(AdminAuditQueryService.InvalidAuditQueryException.class,
                () -> service.listEvents(0, 20, null, null, targetType, null, null, null));
    }

    @Test
    void nonPositiveIdsAndReversedRangeAreRejected() {
        assertThrows(AdminAuditQueryService.InvalidAuditQueryException.class,
                () -> service.listEvents(0, 20, null, 0L, null, null, null, null));
        assertThrows(AdminAuditQueryService.InvalidAuditQueryException.class,
                () -> service.listEvents(0, 20, null, null, null, -3L, null, null));
        assertThrows(AdminAuditQueryService.InvalidAuditQueryException.class,
                () -> service.listEvents(0, 20, null, null, null, null, NOW_OFFSET, NOW_OFFSET.minusSeconds(1)));
    }

    @Test
    void overviewCountsTheLast24Hours() {
        OffsetDateTime since = NOW_OFFSET.minusHours(24);
        when(auditLogRepository.countByCreatedAtAfter(since)).thenReturn(9L);
        when(auditLogRepository.countByActionAndCreatedAtAfter("STAFF_ACCOUNT_CREATED", since)).thenReturn(3L);
        when(auditLogRepository.countByActionAndCreatedAtAfter("ACCOUNT_DEACTIVATED", since)).thenReturn(2L);
        when(auditLogRepository.countByActionAndCreatedAtAfter("STAFF_PASSWORD_RESET", since)).thenReturn(1L);

        assertEquals(new AdminSystemOverviewResponse(since, 9, 3, 2, 1), service.overview());
    }

    @Test
    void responseTypesCarryNoSensitiveFields() {
        List<String> forbidden = List.of(
                "email", "password", "token", "hash", "hmac", "ciphertext", "note", "reason",
                "prescription", "message", "payload", "name");
        for (RecordComponent component : AdminAuditEventResponse.class.getRecordComponents()) {
            String field = component.getName().toLowerCase();
            for (String word : forbidden) {
                assertEquals(false, field.contains(word), "AdminAuditEventResponse." + field);
            }
        }
        // The overview carries counts and its window start only.
        for (RecordComponent component : AdminSystemOverviewResponse.class.getRecordComponents()) {
            Class<?> fieldType = component.getType();
            assertEquals(true, fieldType == long.class || fieldType == OffsetDateTime.class,
                    "AdminSystemOverviewResponse." + component.getName());
        }
        assertEquals(List.of("id", "occurredAt", "actorId", "action", "targetType", "targetId", "ipAddress"),
                Arrays.stream(AdminAuditEventResponse.class.getRecordComponents())
                        .map(RecordComponent::getName).toList());
    }

    private static AuditLog auditLog(Long id, Long actorId, String action, Long targetId, OffsetDateTime at)
            throws Exception {
        AuditLog log = new AuditLog();
        log.setUserId(actorId);
        log.setAction(action);
        log.setEntityType("USER");
        log.setEntityId(targetId);
        log.setIpAddress(java.net.InetAddress.getByName("127.0.0.1"));
        set(log, "id", id);
        set(log, "createdAt", at);
        return log;
    }

    private static void set(AuditLog log, String name, Object value) throws Exception {
        Field field = AuditLog.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(log, value);
    }
}
