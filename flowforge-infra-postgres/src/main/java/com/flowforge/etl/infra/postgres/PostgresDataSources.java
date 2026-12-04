package com.flowforge.etl.infra.postgres;

import org.postgresql.ds.PGSimpleDataSource;

import javax.sql.DataSource;

/**
 * Builds a PostgreSQL {@link DataSource} from the FlowForge environment variables
 * for processes that are not wired by Spring, such as the command-line tools and
 * integration tests. Spring Boot processes use their own pooled data source.
 */
public final class PostgresDataSources {

    public static final String JDBC_URL_ENV = "FLOWFORGE_DB_JDBC_URL";
    public static final String USER_ENV = "FLOWFORGE_DB_USER";
    public static final String PASSWORD_ENV = "FLOWFORGE_DB_PASSWORD";

    private static final String POSTGRES_URL_PREFIX = "jdbc:postgresql:";

    private PostgresDataSources() {
    }

    public static boolean isConfigured() {
        String url = System.getenv(JDBC_URL_ENV);
        return url != null && url.startsWith(POSTGRES_URL_PREFIX)
                && isSet(USER_ENV) && isSet(PASSWORD_ENV);
    }

    /** Creates a non-pooled data source; each {@code getConnection()} opens a new connection. */
    public static DataSource fromEnvironment() {
        return create(required(JDBC_URL_ENV), required(USER_ENV), required(PASSWORD_ENV));
    }

    public static DataSource create(String jdbcUrl, String user, String password) {
        if (jdbcUrl == null || !jdbcUrl.startsWith(POSTGRES_URL_PREFIX)) {
            throw new IllegalStateException(JDBC_URL_ENV + " must use " + POSTGRES_URL_PREFIX);
        }
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setUrl(jdbcUrl);
        dataSource.setUser(user);
        dataSource.setPassword(password);
        return dataSource;
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required environment variable: " + name);
        }
        return value.trim();
    }

    private static boolean isSet(String name) {
        String value = System.getenv(name);
        return value != null && !value.isBlank();
    }
}
