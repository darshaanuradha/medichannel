package com.medichannel.backend.service;

import java.util.Objects;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RateLimitCounterService {

    private static final String INCREMENT_SQL = """
            WITH bucket AS (
                SELECT date_bin(
                    CAST(? AS double precision) * INTERVAL '1 second',
                    statement_timestamp(),
                    TIMESTAMPTZ 'epoch') AS window_start
            )
            INSERT INTO public.staff_activation_rate_limits (
                operation,
                key_version,
                scope_digest,
                window_start,
                request_count,
                expires_at
            )
            SELECT ?, ?, ?, bucket.window_start, 1,
                bucket.window_start
                    + CAST(? AS double precision) * INTERVAL '1 second'
            FROM bucket
            ON CONFLICT (operation, key_version, scope_digest, window_start)
            DO UPDATE SET request_count = LEAST(
                public.staff_activation_rate_limits.request_count + 1,
                CAST(? AS BIGINT))
            RETURNING request_count,
                GREATEST(
                    1,
                    CEIL(EXTRACT(EPOCH FROM (
                        expires_at - statement_timestamp()))))::BIGINT
                    AS retry_after_seconds
            """;

    private final JdbcTemplate jdbcTemplate;
    private final RateLimitScopeHmacService scopeHmacService;

    public RateLimitCounterService(
            JdbcTemplate jdbcTemplate,
            RateLimitScopeHmacService scopeHmacService) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate);
        this.scopeHmacService = Objects.requireNonNull(scopeHmacService);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public CounterResult increment(RateLimitPurpose purpose, String scope) {
        Objects.requireNonNull(purpose, "Rate-limit purpose must not be null");
        VersionedDigest versionedDigest =
                scopeHmacService.computeForActiveKey(purpose, scope);
        try {
            return jdbcTemplate.queryForObject(
                    INCREMENT_SQL,
                    (resultSet, rowNumber) -> new CounterResult(
                            resultSet.getLong("request_count"),
                            resultSet.getLong("retry_after_seconds")),
                    purpose.windowSeconds(),
                    purpose.name(),
                    versionedDigest.keyVersion(),
                    versionedDigest.digest(),
                    purpose.windowSeconds(),
                    purpose.limit() + 1);
        } catch (DataAccessException exception) {
            throw new RateLimitStoreUnavailableException();
        }
    }

    public record CounterResult(long requestCount, long retryAfterSeconds) {
    }
}
