package com.flowforge.etl.connectors.database.postgresql;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/** Opens PostgreSQL connections using the shared FlowForge database settings. */
public final class PostgresConnectionFactory {
    private static final String JDBC_URL_ENV = "FLOWFORGE_DB_JDBC_URL";
    private static final String USER_ENV = "FLOWFORGE_DB_USER";
    private static final String PASSWORD_ENV = "FLOWFORGE_DB_PASSWORD";

    private PostgresConnectionFactory() { }

    public static boolean isConfigured() {
        String url = System.getenv(JDBC_URL_ENV);
        return url != null && url.startsWith("jdbc:postgresql:")
                && isSet(USER_ENV) && isSet(PASSWORD_ENV);
    }

    public static Connection openConnection() throws SQLException {
        String url = required(JDBC_URL_ENV);
        if (!url.startsWith("jdbc:postgresql:")) {
            throw new IllegalStateException("FLOWFORGE_DB_JDBC_URL must use jdbc:postgresql:");
        }
        return DriverManager.getConnection(url, required(USER_ENV), required(PASSWORD_ENV));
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
