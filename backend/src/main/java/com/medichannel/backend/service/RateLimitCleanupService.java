package com.medichannel.backend.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RateLimitCleanupService {

    private static final String DELETE_EXPIRED_SQL = """
            WITH expired AS (
                SELECT id
                FROM public.staff_activation_rate_limits
                WHERE expires_at <= statement_timestamp()
                ORDER BY expires_at, id
                LIMIT 1000
                FOR UPDATE SKIP LOCKED
            )
            DELETE FROM public.staff_activation_rate_limits limits
            USING expired
            WHERE limits.id = expired.id
            """;

    private final JdbcTemplate jdbcTemplate;

    public RateLimitCleanupService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public int deleteExpiredBatch() {
        return jdbcTemplate.update(DELETE_EXPIRED_SQL);
    }
}
