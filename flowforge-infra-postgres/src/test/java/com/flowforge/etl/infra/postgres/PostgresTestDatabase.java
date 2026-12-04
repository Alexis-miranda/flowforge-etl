package com.flowforge.etl.infra.postgres;

import org.flywaydb.core.Flyway;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * The PostgreSQL database used by integration tests.
 *
 * <p>Resolution order:</p>
 * <ol>
 *   <li>{@code FLOWFORGE_DB_JDBC_URL}, {@code FLOWFORGE_DB_USER} and
 *       {@code FLOWFORGE_DB_PASSWORD}, when set. CI and local databases use this; the schema
 *       is expected to be migrated already.</li>
 *   <li>Otherwise a {@code postgres:17-alpine} Testcontainers container, when Docker is
 *       available. It is started once per JVM and migrated with the project's Flyway
 *       migrations.</li>
 *   <li>Otherwise the database is unavailable and tests skip themselves through
 *       {@link #isAvailable()}.</li>
 * </ol>
 */
public final class PostgresTestDatabase {

    private static final String IMAGE = "postgres:17-alpine";
    private static final String MIGRATIONS = "classpath:db/migration/postgresql";

    private static Settings settings;
    private static boolean resolved;

    private PostgresTestDatabase() {
    }

    public static synchronized boolean isAvailable() {
        return settings() != null;
    }

    public static DataSource dataSource() {
        Settings current = required();
        return PostgresDataSources.create(current.jdbcUrl(), current.user(), current.password());
    }

    public static Connection openConnection() throws SQLException {
        return dataSource().getConnection();
    }

    public static String jdbcUrl() {
        return required().jdbcUrl();
    }

    public static String user() {
        return required().user();
    }

    public static String password() {
        return required().password();
    }

    private static Settings required() {
        Settings current = settings();
        if (current == null) {
            throw new IllegalStateException(
                    "No PostgreSQL test database: set FLOWFORGE_DB_* or make Docker available");
        }
        return current;
    }

    private static synchronized Settings settings() {
        if (!resolved) {
            resolved = true;
            settings = PostgresDataSources.isConfigured() ? fromEnvironment() : fromContainer();
        }
        return settings;
    }

    private static Settings fromEnvironment() {
        return new Settings(
                System.getenv(PostgresDataSources.JDBC_URL_ENV).trim(),
                System.getenv(PostgresDataSources.USER_ENV).trim(),
                System.getenv(PostgresDataSources.PASSWORD_ENV).trim());
    }

    private static Settings fromContainer() {
        if (!dockerAvailable()) {
            return null;
        }
        // Stopped by Testcontainers' Ryuk sidecar when the test JVM exits.
        PostgreSQLContainer container = new PostgreSQLContainer(IMAGE)
                .withDatabaseName("flowforge")
                .withUsername("flowforge")
                .withPassword("flowforge-test");
        container.start();
        Settings started = new Settings(
                container.getJdbcUrl(), container.getUsername(), container.getPassword());
        Flyway.configure()
                .dataSource(started.jdbcUrl(), started.user(), started.password())
                .locations(MIGRATIONS)
                .load()
                .migrate();
        return started;
    }

    private static boolean dockerAvailable() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    private record Settings(String jdbcUrl, String user, String password) {
    }
}
