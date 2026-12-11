package com.medichannel.backend.repository;

import com.medichannel.backend.entity.AuditLog;
import java.time.OffsetDateTime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long>, JpaSpecificationExecutor<AuditLog> {

    // AD-04 system overview counts.
    long countByCreatedAtAfter(OffsetDateTime since);

    long countByActionAndCreatedAtAfter(String action, OffsetDateTime since);
}
