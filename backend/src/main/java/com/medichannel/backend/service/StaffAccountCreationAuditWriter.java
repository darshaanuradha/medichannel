package com.medichannel.backend.service;

import com.medichannel.backend.entity.AuditLog;
import com.medichannel.backend.repository.AuditLogRepository;
import com.medichannel.backend.security.ClientIpResolver;
import java.util.Objects;
import org.springframework.stereotype.Component;

@Component
public class StaffAccountCreationAuditWriter {

    private final AuditLogRepository auditLogRepository;

    public StaffAccountCreationAuditWriter(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
    }

    public void recordCreated(long adminId, long staffAccountId) {
        AuditLog auditLog = new AuditLog();
        auditLog.setUserId(adminId);
        auditLog.setAction("STAFF_ACCOUNT_CREATED");
        auditLog.setEntityType("USER");
        auditLog.setEntityId(staffAccountId);
        auditLog.setIpAddress(ClientIpResolver.resolveCurrentRequestIp());
        auditLogRepository.saveAndFlush(auditLog);
    }

    public void recordActivated(long actorUserId, long staffAccountId) {
        AuditLog auditLog = new AuditLog();
        auditLog.setUserId(actorUserId);
        auditLog.setAction("STAFF_ACCOUNT_ACTIVATED");
        auditLog.setEntityType("USER");
        auditLog.setEntityId(staffAccountId);
        auditLog.setIpAddress(ClientIpResolver.resolveCurrentRequestIp());
        auditLogRepository.saveAndFlush(auditLog);
    }

    public void recordActivationCodeReissued(long adminId, long staffAccountId) {
        AuditLog auditLog = new AuditLog();
        auditLog.setUserId(adminId);
        auditLog.setAction("STAFF_ACTIVATION_CODE_REISSUED");
        auditLog.setEntityType("USER");
        auditLog.setEntityId(staffAccountId);
        auditLog.setIpAddress(ClientIpResolver.resolveCurrentRequestIp());
        auditLogRepository.saveAndFlush(auditLog);
    }
}
