package com.medichannel.backend.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Automatically applies the idempotent local development sample data seed script on startup
 * when the {@code dev} Spring profile is active against a local PostgreSQL datasource.
 */
@Component
@Profile("dev")
@ConditionalOnProperty(
        prefix = "medichannel.seed.dev",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
@Order(Ordered.LOWEST_PRECEDENCE)
public class DevSampleDataSeedRunner implements ApplicationRunner {

    static final String DEFAULT_SEED_RESOURCE = "db/seed/dev-sample-data.sql";

    private static final Logger log = LoggerFactory.getLogger(DevSampleDataSeedRunner.class);
    private static final String JDBC_POSTGRES_PREFIX = "jdbc:postgresql://";
    private static final Set<String> LOCAL_HOSTS = Set.of(
            "localhost",
            "127.0.0.1",
            "::1",
            "[::1]",
            "host.docker.internal");

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final String datasourceUrl;
    private final Resource seedResource;

    public DevSampleDataSeedRunner(
            JdbcTemplate jdbcTemplate,
            TransactionTemplate transactionTemplate,
            @Value("${spring.datasource.url:}") String datasourceUrl) {
        this(
                jdbcTemplate,
                transactionTemplate,
                datasourceUrl,
                new ClassPathResource(DEFAULT_SEED_RESOURCE));
    }

    DevSampleDataSeedRunner(
            JdbcTemplate jdbcTemplate,
            TransactionTemplate transactionTemplate,
            String datasourceUrl,
            Resource seedResource) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate must not be null");
        this.transactionTemplate = Objects.requireNonNull(
                transactionTemplate, "transactionTemplate must not be null");
        this.datasourceUrl = datasourceUrl == null ? "" : datasourceUrl.trim();
        this.seedResource = Objects.requireNonNull(seedResource, "seedResource must not be null");
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!isLocalPostgresUrl(datasourceUrl)) {
            log.warn(
                    "Skipping dev sample data seed because datasource URL does not target a local PostgreSQL host.");
            return;
        }

        String sql = readSeedScript();
        log.info("Running local development sample data seeder ({})...", seedResource.getDescription());
        transactionTemplate.executeWithoutResult(status -> jdbcTemplate.execute(sql));
        log.info("Local development sample data seed completed.");
    }

    static boolean isLocalPostgresUrl(String url) {
        if (url == null) {
            return false;
        }
        String trimmed = url.trim();
        if (!trimmed.toLowerCase(Locale.ROOT).startsWith(JDBC_POSTGRES_PREFIX)) {
            return false;
        }
        try {
            URI uri = URI.create(trimmed.substring("jdbc:".length()));
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                return false;
            }
            return LOCAL_HOSTS.contains(host.toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private String readSeedScript() {
        try {
            return seedResource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException(
                    "Failed to read dev seed script: " + seedResource.getDescription(), ex);
        }
    }
}
