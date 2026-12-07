package com.flowforge.etl.api.user;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Creates or refreshes the shared, read-only account of a public demo
 * ({@code FLOWFORGE_DEMO_USERNAME} / {@code FLOWFORGE_DEMO_PASSWORD}). Does nothing when the
 * username is not set, which is the default.
 *
 * <p>The account is always a VIEWER, so it can read executions and results but cannot
 * upload, submit or administer anything; the backend enforces this, not the dashboard.
 * Its password is reset to the configured value on every startup, so the credentials
 * published on the portfolio keep working even if an ADMIN changed them.</p>
 */
@Component
@Order(2)
public class DemoAccountInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final String username;
    private final String password;

    public DemoAccountInitializer(
            JdbcTemplate jdbc,
            PasswordEncoder passwordEncoder,
            @Value("${flowforge.demo.username:}") String username,
            @Value("${flowforge.demo.password:}") String password) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.username = username == null ? "" : username.trim();
        this.password = password == null ? "" : password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (username.isEmpty()) {
            return;
        }
        if (!username.matches("[A-Za-z0-9._-]{3,100}")) {
            throw new IllegalStateException("FLOWFORGE_DEMO_USERNAME must be 3-100 characters: "
                    + "letters, numbers, dot, underscore or hyphen");
        }
        if (password.length() < UserAdministrationService.MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException("FLOWFORGE_DEMO_PASSWORD must contain at least "
                    + UserAdministrationService.MIN_PASSWORD_LENGTH + " characters");
        }

        // Never demote an existing ADMIN that happens to share the configured name.
        int written = jdbc.update("""
                INSERT INTO flowforge_app_user (username, password_hash, role, enabled)
                VALUES (?, ?, 'VIEWER', TRUE)
                ON CONFLICT (username) DO UPDATE SET
                    password_hash = EXCLUDED.password_hash, enabled = TRUE
                WHERE flowforge_app_user.role = 'VIEWER'
                """, username, passwordEncoder.encode(password));
        if (written == 0) {
            throw new IllegalStateException(
                    "FLOWFORGE_DEMO_USERNAME names an existing ADMIN account; choose another name");
        }
    }
}
