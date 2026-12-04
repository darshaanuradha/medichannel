package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.medichannel.backend.entity.AuditLog;
import com.medichannel.backend.repository.AuditLogRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** AD-04: the writer stores ids and the action name only. */
class AdminAuditWriterTest {

    @Test
    void storesActorActionAndUserTargetOnly() {
        AuditLogRepository repository = mock(AuditLogRepository.class);

        new AdminAuditWriter(repository).recordUserEvent(1L, AdminAuditAction.ACCOUNT_DEACTIVATED, 10L);

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(repository).saveAndFlush(captor.capture());
        AuditLog saved = captor.getValue();
        assertEquals(1L, saved.getUserId());
        assertEquals("ACCOUNT_DEACTIVATED", saved.getAction());
        assertEquals("USER", saved.getEntityType());
        assertEquals(10L, saved.getEntityId());
        assertNull(saved.getId());
        assertNull(saved.getCreatedAt());
    }

    @Test
    void requiresActionAndTarget() {
        AdminAuditWriter writer = new AdminAuditWriter(mock(AuditLogRepository.class));

        assertThrows(NullPointerException.class, () -> writer.recordUserEvent(1L, null, 10L));
        assertThrows(NullPointerException.class,
                () -> writer.recordUserEvent(1L, AdminAuditAction.STAFF_PASSWORD_RESET, null));
    }
}
