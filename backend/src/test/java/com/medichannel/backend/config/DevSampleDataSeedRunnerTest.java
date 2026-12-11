package com.medichannel.backend.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

class DevSampleDataSeedRunnerTest {

    @Test
    void classpathSeedScriptExistsAndContainsDoBlock() throws Exception {
        ClassPathResource resource = new ClassPathResource(DevSampleDataSeedRunner.DEFAULT_SEED_RESOURCE);
        assertTrue(resource.exists(), "Classpath dev seed script should exist");
        String content = resource.getContentAsString(StandardCharsets.UTF_8);
        assertTrue(content.contains("DO $$"), "Seed script should contain PL/pgSQL DO block");
        assertFalse(content.trim().startsWith("BEGIN;"), "Classpath seed script should not wrap outer BEGIN;");
    }

    @Test
    void acceptsLocalPostgresUrls() {
        assertTrue(DevSampleDataSeedRunner.isLocalPostgresUrl(
                "jdbc:postgresql://localhost:5432/medichannel_dev"));
        assertTrue(DevSampleDataSeedRunner.isLocalPostgresUrl(
                "jdbc:postgresql://127.0.0.1:5432/medichannel_dev?sslmode=disable"));
        assertTrue(DevSampleDataSeedRunner.isLocalPostgresUrl(
                "jdbc:postgresql://[::1]:5432/medichannel_dev"));
        assertTrue(DevSampleDataSeedRunner.isLocalPostgresUrl(
                "jdbc:postgresql://host.docker.internal:5432/medichannel_dev"));
    }

    @Test
    void rejectsRemoteNonLocalOrNonPostgresUrls() {
        assertFalse(DevSampleDataSeedRunner.isLocalPostgresUrl(""));
        assertFalse(DevSampleDataSeedRunner.isLocalPostgresUrl(null));
        assertFalse(DevSampleDataSeedRunner.isLocalPostgresUrl(
                "jdbc:postgresql://db.production.internal:5432/medichannel"));
        assertFalse(DevSampleDataSeedRunner.isLocalPostgresUrl(
                "jdbc:postgresql://localhost.evil.com:5432/medichannel"));
        assertFalse(DevSampleDataSeedRunner.isLocalPostgresUrl(
                "jdbc:postgresql://localhost:5432,remote.example.com:5432/medichannel"));
        assertFalse(DevSampleDataSeedRunner.isLocalPostgresUrl("jdbc:h2:mem:testdb"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void executesSeedScriptInsideTransactionForLocalPostgresUrl() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);
        doAnswer(invocation -> {
            Consumer<TransactionStatus> action = invocation.getArgument(0);
            action.accept(mock(TransactionStatus.class));
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());

        String sampleSql = "DO $$ BEGIN NULL; END; $$;";
        DevSampleDataSeedRunner runner = new DevSampleDataSeedRunner(
                jdbcTemplate,
                transactionTemplate,
                "jdbc:postgresql://localhost:5432/medichannel_dev",
                new ByteArrayResource(sampleSql.getBytes(StandardCharsets.UTF_8)));

        runner.run(new DefaultApplicationArguments());

        verify(transactionTemplate).executeWithoutResult(any());
        verify(jdbcTemplate).execute(sampleSql);
    }

    @Test
    void skipsSeedingForRemotePostgresUrl() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);

        DevSampleDataSeedRunner runner = new DevSampleDataSeedRunner(
                jdbcTemplate,
                transactionTemplate,
                "jdbc:postgresql://prod.medichannel.lk:5432/medichannel",
                new ByteArrayResource("DO $$ BEGIN NULL; END; $$;".getBytes(StandardCharsets.UTF_8)));

        runner.run(new DefaultApplicationArguments());

        verify(transactionTemplate, never()).executeWithoutResult(any());
        verify(jdbcTemplate, never()).execute(anyString());
    }
}
