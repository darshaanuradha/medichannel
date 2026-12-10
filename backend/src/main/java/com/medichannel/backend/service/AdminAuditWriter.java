package com.medichannel.backend.service;

import com.medichannel.backend.entity.AuditLog;
import com.medichannel.backend.repository.AuditLogRepository;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * AD-04 (proposed): writes ADMIN account events to {@code audit_logs}. Callers run inside their
 * own transaction, so the event is committed or rolled back together with the change it records.
 * Only ids and the action name are stored.
 */
@Component
public class AdminAuditWriter {

    private final AuditLogRepository auditLogRepository;

    public AdminAuditWriter(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
    }

    public void recordUserEvent(Long actorUserId, AdminAuditAction action, Long targetUserId) {
        Objects.requireNonNull(action, "Audit action must not be null");
        Objects.requireNonNull(targetUserId, "Audit target id must not be null");
        AuditLog auditLog = new AuditLog();
        auditLog.setUserId(actorUserId);
        auditLog.setAction(action.name());
        auditLog.setEntityType(AdminAuditAction.TARGET_USER);
        auditLog.setEntityId(targetUserId);
        auditLogRepository.saveAndFlush(auditLog);
    }
}
