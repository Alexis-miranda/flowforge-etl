package com.flowforge.etl.api.user;

import com.flowforge.etl.infra.postgres.PostgresTestDatabase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Connection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Runs the user rules against PostgreSQL inside one transaction that is rolled back, so the
 * test can disable every existing ADMIN to reach the "last admin" case without touching
 * the shared database.
 */
class UserAdministrationServiceIntegrationTest {

    private Connection connection;
    private JdbcTemplate jdbc;
    private UserAdministrationService users;

    @BeforeEach
    void openRolledBackTransaction() throws Exception {
        assumeTrue(PostgresTestDatabase.isAvailable(), "PostgreSQL is not available");
        connection = PostgresTestDatabase.openConnection();
        connection.setAutoCommit(false);
        jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
        // Cost 4 keeps the test fast; production uses 12.
        users = new UserAdministrationService(jdbc, new BCryptPasswordEncoder(4));
        jdbc.update("UPDATE flowforge_app_user SET enabled = FALSE WHERE role = 'ADMIN'");
    }

    @AfterEach
    void rollback() throws Exception {
        if (connection != null) {
            connection.rollback();
            connection.close();
        }
    }

    @Test
    void shouldCreateUserWithHashedPassword() {
        UserAdministrationService.UserAccount created =
                users.create("it-viewer", "LongPassword123!", "VIEWER");

        assertEquals("VIEWER", created.role());
        assertTrue(created.enabled());
        String hash = jdbc.queryForObject(
                "SELECT password_hash FROM flowforge_app_user WHERE username = 'it-viewer'", String.class);
        assertTrue(hash.startsWith("$2"), "password must be stored as a BCrypt hash");
    }

    @Test
    void shouldRejectDuplicateUsernameAsConflict() {
        users.create("it-viewer", "LongPassword123!", "VIEWER");

        ResponseStatusException conflict = assertThrows(ResponseStatusException.class,
                () -> users.create("it-viewer", "LongPassword123!", "VIEWER"));
        assertEquals(409, conflict.getStatusCode().value());
    }

    @Test
    void shouldRejectShortPasswordAndUnknownRole() {
        assertThrows(IllegalArgumentException.class, () -> users.create("it-user", "short", "VIEWER"));
        assertThrows(IllegalArgumentException.class, () -> users.create("it-user", "LongPassword123!", "ROOT"));
    }

    @Test
    void shouldRefuseToDisableOrDemoteTheLastEnabledAdmin() {
        users.create("it-admin", "LongPassword123!", "ADMIN");

        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> users.setEnabled("it-admin", false)).getStatusCode().value());
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> users.setRole("it-admin", "VIEWER")).getStatusCode().value());
    }

    @Test
    void shouldAllowDisablingAnAdminWhenAnotherRemains() {
        users.create("it-admin-a", "LongPassword123!", "ADMIN");
        users.create("it-admin-b", "LongPassword123!", "ADMIN");

        assertFalse(users.setEnabled("it-admin-a", false).enabled());
        assertEquals("VIEWER", users.setRole("it-admin-a", "VIEWER").role());
    }

    @Test
    void shouldChangePasswordAndReportUnknownUser() {
        users.create("it-viewer", "LongPassword123!", "VIEWER");
        String before = jdbc.queryForObject(
                "SELECT password_hash FROM flowforge_app_user WHERE username = 'it-viewer'", String.class);

        users.changePassword("it-viewer", "AnotherLongPassword1!");

        String after = jdbc.queryForObject(
                "SELECT password_hash FROM flowforge_app_user WHERE username = 'it-viewer'", String.class);
        assertFalse(before.equals(after));
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> users.changePassword("nobody-here", "AnotherLongPassword1!")).getStatusCode().value());
    }
}
