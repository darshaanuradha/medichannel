package com.medichannel.backend.service;

import com.medichannel.backend.dto.AdminAuditEventPageResponse;
import com.medichannel.backend.dto.AdminAuditEventResponse;
import com.medichannel.backend.dto.AdminSystemOverviewResponse;
import com.medichannel.backend.entity.AuditLog;
import com.medichannel.backend.repository.AuditLogRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AD-04 (proposed — pending TL-01 approval of filters and paging): read-only audit view and
 * system overview for ADMIN. Returns operational metadata only.
 */
@Service
public class AdminAuditQueryService {

    public static final int MAX_PAGE_SIZE = 100;
    public static final Duration OVERVIEW_WINDOW = Duration.ofHours(24);

    private final AuditLogRepository auditLogRepository;
    private final Clock clock;

    @Autowired
    public AdminAuditQueryService(AuditLogRepository auditLogRepository) {
        this(auditLogRepository, Clock.systemUTC());
    }

    AdminAuditQueryService(AuditLogRepository auditLogRepository, Clock clock) {
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(readOnly = true)
    public AdminAuditEventPageResponse listEvents(
            int page,
            int size,
            String action,
            Long actorId,
            String targetType,
            Long targetId,
            OffsetDateTime from,
            OffsetDateTime to) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidAuditQueryException();
        }
        if (action != null && !isKnownAction(action)) {
            throw new InvalidAuditQueryException();
        }
        if (targetType != null && !AdminAuditAction.ALLOWED_TARGET_TYPES.contains(targetType)) {
            throw new InvalidAuditQueryException();
        }
        if ((actorId != null && actorId < 1) || (targetId != null && targetId < 1)) {
            throw new InvalidAuditQueryException();
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new InvalidAuditQueryException();
        }

        List<Specification<AuditLog>> filters = new ArrayList<>();
        if (action != null) {
            filters.add((root, query, cb) -> cb.equal(root.get("action"), action));
        }
        if (actorId != null) {
            filters.add((root, query, cb) -> cb.equal(root.get("userId"), actorId));
        }
        if (targetType != null) {
            filters.add((root, query, cb) -> cb.equal(root.get("entityType"), targetType));
        }
        if (targetId != null) {
            filters.add((root, query, cb) -> cb.equal(root.get("entityId"), targetId));
        }
        if (from != null) {
            filters.add((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), from));
        }
        if (to != null) {
            filters.add((root, query, cb) -> cb.lessThan(root.get("createdAt"), to));
        }

        PageRequest pageable = PageRequest.of(
                page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        Page<AuditLog> result = auditLogRepository.findAll(Specification.allOf(filters), pageable);

        return new AdminAuditEventPageResponse(
                result.getContent().stream().map(AdminAuditQueryService::toResponse).toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public AdminSystemOverviewResponse overview() {
        OffsetDateTime since = OffsetDateTime.now(clock).minus(OVERVIEW_WINDOW);
        return new AdminSystemOverviewResponse(
                since,
                auditLogRepository.countByCreatedAtAfter(since),
                auditLogRepository.countByActionAndCreatedAtAfter(
                        AdminAuditAction.STAFF_ACCOUNT_CREATED.name(), since),
                auditLogRepository.countByActionAndCreatedAtAfter(
                        AdminAuditAction.ACCOUNT_DEACTIVATED.name(), since),
                auditLogRepository.countByActionAndCreatedAtAfter(
                        AdminAuditAction.STAFF_PASSWORD_RESET.name(), since));
    }

    private static boolean isKnownAction(String action) {
        for (AdminAuditAction known : AdminAuditAction.values()) {
            if (known.name().equals(action)) {
                return true;
            }
        }
        return false;
    }

    private static AdminAuditEventResponse toResponse(AuditLog log) {
        return new AdminAuditEventResponse(
                String.valueOf(log.getId()),
                log.getCreatedAt(),
                log.getUserId() == null ? null : String.valueOf(log.getUserId()),
                log.getAction(),
                log.getEntityType(),
                log.getEntityId() == null ? null : String.valueOf(log.getEntityId()),
                log.getIpAddress() == null ? null : log.getIpAddress().getHostAddress());
    }

    public static final class InvalidAuditQueryException extends RuntimeException {

        public InvalidAuditQueryException() {
            super("Invalid audit query");
        }
    }
}
