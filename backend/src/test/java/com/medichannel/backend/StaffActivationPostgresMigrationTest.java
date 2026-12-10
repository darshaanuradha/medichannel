package com.medichannel.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.util.Locale;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

class StaffActivationPostgresMigrationTest {

    @Test
    void flywayBackfillsLegacyRowsBeforeApplyingV6() throws Exception {
        TestDatabase database = TestDatabase.fromEnvironment();
        DataSource dataSource = database.dataSource();
        verifyDisposableDatabase(dataSource, database);

        assertEquals(0, queryForInt(
                dataSource,
                "SELECT COUNT(*) FROM pg_tables WHERE schemaname = 'public'"));

        Flyway throughV5 = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .schemas("public")
                .defaultSchema("public")
                .target(MigrationVersion.fromVersion("5"))
                .load();
        assertEquals(5, throughV5.migrate().migrationsExecuted);
        assertEquals(5, queryForInt(
                dataSource,
                "SELECT COUNT(*) FROM public.flyway_schema_history "
                        + "WHERE success = TRUE"));

        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(
                    connection,
                    new ClassPathResource("db/v6-test/seed_legacy_users.sql"));
        }

        Flyway throughV6 = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .schemas("public")
                .defaultSchema("public")
                .target(MigrationVersion.fromVersion("6"))
                .load();
        assertEquals(1, throughV6.migrate().migrationsExecuted);
        throughV6.validate();
        assertEquals(6, queryForInt(
                dataSource,
                "SELECT COUNT(*) FROM public.flyway_schema_history "
                        + "WHERE success = TRUE"));

        assertEquals("ACTIVE", queryForString(
                dataSource,
                "SELECT account_status FROM public.users "
                        + "WHERE email_hmac = 'synthetic-active-email-hmac'"));
        assertTrue(queryForBoolean(
                dataSource,
                "SELECT active FROM public.users "
                        + "WHERE email_hmac = 'synthetic-active-email-hmac'"));
        assertEquals("DEACTIVATED", queryForString(
                dataSource,
                "SELECT account_status FROM public.users "
                        + "WHERE email_hmac = 'synthetic-inactive-email-hmac'"));
        assertFalse(queryForBoolean(
                dataSource,
                "SELECT active FROM public.users "
                        + "WHERE email_hmac = 'synthetic-inactive-email-hmac'"));
    }

    private static void verifyDisposableDatabase(
            DataSource dataSource,
            TestDatabase database) {
        assertEquals(database.databaseName(), queryForString(
                dataSource,
                "SELECT current_database()"));
        assertEquals("127.0.0.1", queryForString(
                dataSource,
                "SELECT host(inet_server_addr())"));
        assertEquals(database.port(), queryForInt(
                dataSource,
                "SELECT current_setting('port')::integer"));
        assertEquals(18, queryForInt(
                dataSource,
                "SELECT current_setting('server_version_num')::integer / 10000"));

        String actualDataDirectory = queryForString(
                dataSource,
                "SELECT current_setting('data_directory')");
        assertEquals(normalizedPath(database.dataDirectory()),
                normalizedPath(actualDataDirectory));
    }

    private static String normalizedPath(String path) {
        return Path.of(path)
                .toAbsolutePath()
                .normalize()
                .toString()
                .toLowerCase(Locale.ROOT);
    }

    private static int queryForInt(DataSource dataSource, String sql) {
        return new org.springframework.jdbc.core.JdbcTemplate(dataSource)
                .queryForObject(sql, Integer.class);
    }

    private static boolean queryForBoolean(DataSource dataSource, String sql) {
        return new org.springframework.jdbc.core.JdbcTemplate(dataSource)
                .queryForObject(sql, Boolean.class);
    }

    private static String queryForString(DataSource dataSource, String sql) {
        return new org.springframework.jdbc.core.JdbcTemplate(dataSource)
                .queryForObject(sql, String.class);
    }

    private record TestDatabase(
            String url,
            String username,
            String databaseName,
            int port,
            String dataDirectory) {

        static TestDatabase fromEnvironment() {
            String databaseName = requiredEnvironmentValue(
                    "MEDICHANNEL_TEST_POSTGRES_DATABASE");
            int port = Integer.parseInt(requiredEnvironmentValue(
                    "MEDICHANNEL_TEST_POSTGRES_PORT"));
            String url = requiredEnvironmentValue(
                    "MEDICHANNEL_TEST_POSTGRES_URL");
            String dataDirectory = requiredEnvironmentValue(
                    "MEDICHANNEL_TEST_POSTGRES_DATA_DIRECTORY");
            String username = requiredEnvironmentValue(
                    "MEDICHANNEL_TEST_POSTGRES_USERNAME");
            Path clusterRoot = Path.of(requiredEnvironmentValue(
                    "MEDICHANNEL_TEST_POSTGRES_CLUSTER_ROOT"))
                    .toAbsolutePath()
                    .normalize();
            Path clusterDirectory = Path.of(dataDirectory)
                    .toAbsolutePath()
                    .normalize();
            boolean absoluteDataDirectory = clusterDirectory.isAbsolute();
            boolean underTemporaryClusterRoot = clusterRoot.isAbsolute()
                    && clusterRoot.getFileName().toString()
                            .startsWith("medichannel-stage2d-postgres-")
                    && clusterDirectory.equals(
                            clusterRoot.resolve("data").toAbsolutePath().normalize());
            boolean dataDirectoryLeaf = "data".equalsIgnoreCase(
                    clusterDirectory.getFileName().toString());
            boolean validDataDirectory = absoluteDataDirectory
                    && underTemporaryClusterRoot
                    && dataDirectoryLeaf;

            boolean validDatabaseName =
                    databaseName.startsWith("medichannel_stage2d_");
            boolean validPort = port > 0;
            boolean validUrl = url.equals(
                    "jdbc:postgresql://127.0.0.1:" + port + "/" + databaseName);
            if (!validDatabaseName
                    || !validPort
                    || !validUrl
                    || !validDataDirectory) {
                throw new IllegalStateException(
                        "Disposable PostgreSQL test identity is invalid "
                                + "(databaseName=" + validDatabaseName
                                + ", port=" + validPort
                                + ", url=" + validUrl
                                + ", dataDirectory=" + validDataDirectory
                                + ", absolute=" + absoluteDataDirectory
                                + ", tempCluster=" + underTemporaryClusterRoot
                                + ", leaf=" + dataDirectoryLeaf + ")");
            }

            return new TestDatabase(
                    url,
                    username,
                    databaseName,
                    port,
                    dataDirectory);
        }

        DataSource dataSource() {
            DriverManagerDataSource dataSource = new DriverManagerDataSource();
            dataSource.setDriverClassName("org.postgresql.Driver");
            dataSource.setUrl(url);
            dataSource.setUsername(username);
            dataSource.setPassword("");
            return dataSource;
        }
    }

    private static String requiredEnvironmentValue(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    "Required disposable PostgreSQL test setting is missing: " + name);
        }
        return value;
    }
}
