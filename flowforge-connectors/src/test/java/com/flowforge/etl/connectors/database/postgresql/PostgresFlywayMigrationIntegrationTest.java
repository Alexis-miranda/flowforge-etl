package com.flowforge.etl.connectors.database.postgresql;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the Flyway migrations against throwaway databases, so the shared test
 * database is never altered. The configured user needs the CREATEDB privilege.
 */
class PostgresFlywayMigrationIntegrationTest {

    private static final String MIGRATIONS = "classpath:db/migration/postgresql";

    private static final Set<String> EXPECTED_TABLES = Set.of(
            "etlexecution",
            "etlstepexecution",
            "etlexecutionlease",
            "etloutboxmessage",
            "etlpipelineexecutionrequest",
            "cashloadcontrol",
            "cashstaging",
            "cashrejected",
            "t_master_cash",
            "cashoutputdelivery",
            "flowforge_source_registry",
            "frontsimulatorreceipt",
            "flowforge_app_user");

    private final List<String> createdDatabases = new ArrayList<>();

    @BeforeEach
    void requirePostgres() {
        Assumptions.assumeTrue(
                PostgresConnectionFactory.isConfigured(),
                "PostgreSQL migration test requires FLOWFORGE_DB_JDBC_URL, FLOWFORGE_DB_USER and FLOWFORGE_DB_PASSWORD");
    }

    @AfterEach
    void dropDatabases() throws SQLException {
        try (Connection connection = adminConnection(); Statement statement = connection.createStatement()) {
            for (String database : createdDatabases) {
                statement.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void shouldCreateTheFullSchemaOnAnEmptyDatabaseAndBeIdempotent() throws SQLException {
        String url = createDatabase();

        int available = flyway(url).info().pending().length;
        MigrateResult first = flyway(url).migrate();
        MigrateResult second = flyway(url).migrate();

        assertTrue(first.success);
        assertTrue(available >= 1);
        assertEquals(available, first.migrationsExecuted, "every migration must run on an empty database");
        assertEquals(0, second.migrationsExecuted);
        assertEquals(0, flyway(url).info().pending().length);
        assertEquals(EXPECTED_TABLES, tables(url));
    }

    @Test
    void shouldUpgradeADatabaseCreatedWithTheLegacyScripts() throws Exception {
        String url = createDatabase();
        // Reproduces an installation built by hand before Flyway: only 001 and 002 applied.
        executeScript(url, "/legacy-postgresql/001-request-outbox.sql");
        executeScript(url, "/legacy-postgresql/002-cash-schema.sql");

        int available = flyway(url).info().pending().length;
        MigrateResult result = flyway(url).migrate();

        assertTrue(result.success);
        assertEquals(available, result.migrationsExecuted,
                "V1 and every later migration must run after the version 0 baseline");
        assertEquals(EXPECTED_TABLES, tables(url));
        assertEquals(
                Set.of("etlexecution_record_counts_check", "etlexecution_terminal_timestamp_check"),
                namedExecutionConstraints(url),
                "the former 003 upgrade must normalize the execution constraint names");
    }

    private Flyway flyway(String url) {
        return Flyway.configure()
                .dataSource(url, env("FLOWFORGE_DB_USER"), env("FLOWFORGE_DB_PASSWORD"))
                .locations(MIGRATIONS)
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .load();
    }

    private String createDatabase() throws SQLException {
        String name = "flowforge_flyway_it_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        try (Connection connection = adminConnection(); Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + name);
        }
        createdDatabases.add(name);
        return withDatabase(env("FLOWFORGE_DB_JDBC_URL"), name);
    }

    private static Set<String> tables(String url) throws SQLException {
        Set<String> tables = new TreeSet<>();
        try (Connection connection = connect(url);
             ResultSet rows = connection.createStatement().executeQuery(
                     "SELECT table_name FROM information_schema.tables "
                             + "WHERE table_schema = 'public' AND table_type = 'BASE TABLE' "
                             + "AND table_name <> 'flyway_schema_history'")) {
            while (rows.next()) {
                tables.add(rows.getString(1));
            }
        }
        return Set.copyOf(tables);
    }

    private static Set<String> namedExecutionConstraints(String url) throws SQLException {
        Set<String> names = new TreeSet<>();
        try (Connection connection = connect(url);
             ResultSet rows = connection.createStatement().executeQuery(
                     "SELECT conname FROM pg_constraint "
                             + "WHERE conrelid = 'public.etlexecution'::regclass AND contype = 'c' "
                             + "AND conname IN ('etlexecution_check', 'etlexecution_check1', "
                             + "'etlexecution_record_counts_check', 'etlexecution_terminal_timestamp_check')")) {
            while (rows.next()) {
                names.add(rows.getString(1));
            }
        }
        return Set.copyOf(names);
    }

    private static void executeScript(String url, String resource) throws IOException, SQLException {
        String sql;
        try (InputStream input = PostgresFlywayMigrationIntegrationTest.class.getResourceAsStream(resource)) {
            if (input == null) {
                throw new IllegalStateException("Missing test resource " + resource);
            }
            sql = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        try (Connection connection = connect(url); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static Connection adminConnection() throws SQLException {
        return connect(env("FLOWFORGE_DB_JDBC_URL"));
    }

    private static Connection connect(String url) throws SQLException {
        return DriverManager.getConnection(url, env("FLOWFORGE_DB_USER"), env("FLOWFORGE_DB_PASSWORD"));
    }

    static String withDatabase(String jdbcUrl, String database) {
        int hostStart = jdbcUrl.indexOf("//") + 2;
        int pathStart = jdbcUrl.indexOf('/', hostStart);
        int queryStart = jdbcUrl.indexOf('?', hostStart);
        String prefix = jdbcUrl.substring(0, pathStart < 0 ? (queryStart < 0 ? jdbcUrl.length() : queryStart) : pathStart);
        String query = queryStart < 0 ? "" : jdbcUrl.substring(queryStart);
        return prefix + "/" + database + query;
    }

    private static String env(String name) {
        return System.getenv(name);
    }
}
