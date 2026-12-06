package com.medichannel.backend.service;

import com.medichannel.backend.entity.AuditLog;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.AuditLogRepository;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditLogService {

    public static final ZoneId COLOMBO_ZONE = ZoneId.of("Asia/Colombo");
    public static final String ACTION_CONSULTATION_SUMMARY_VIEWED = "CONSULTATION_SUMMARY_VIEWED";
    public static final String ENTITY_CONSULTATION = "CONSULTATION";

    // Strict IPv4/IPv6 literal check so InetAddress.getByName never performs DNS lookups
    private static final Pattern IP_LITERAL_PATTERN = Pattern.compile(
            "^(?:\\d{1,3}(?:\\.\\d{1,3}){3}|[0-9a-fA-F:]+)$");

    private final AuditLogRepository auditLogRepository;
    private final Clock clock;

    @Autowired
    public AuditLogService(AuditLogRepository auditLogRepository) {
        this(auditLogRepository, Clock.system(COLOMBO_ZONE));
    }

    public AuditLogService(AuditLogRepository auditLogRepository, Clock clock) {
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional
    public AuditLog recordEvent(
            User actor,
            String action,
            String entityType,
            Long entityId,
            String remoteAddress) {
        Objects.requireNonNull(action, "Audit action must not be null");

        OffsetDateTime now = ZonedDateTime.now(clock)
                .withZoneSameInstant(COLOMBO_ZONE)
                .toOffsetDateTime();

        AuditLog entry = new AuditLog();
        entry.setUser(actor);
        entry.setAction(action);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        entry.setIpAddress(parseIpLiteralOrNull(remoteAddress));
        entry.setCreatedAt(now);
        return auditLogRepository.saveAndFlush(entry);
    }

    private static InetAddress parseIpLiteralOrNull(String remoteAddress) {
        if (remoteAddress == null) {
            return null;
        }
        String trimmed = remoteAddress.trim();
        if (trimmed.isEmpty() || !IP_LITERAL_PATTERN.matcher(trimmed).matches()) {
            return null;
        }
        try {
            return InetAddress.getByName(trimmed);
        } catch (UnknownHostException exception) {
            return null;
        }
    }
}
