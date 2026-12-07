package com.flowforge.etl.api.user;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(1)
public class AdminUserInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;

    public AdminUserInitializer(JdbcTemplate jdbc, PasswordEncoder passwordEncoder) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        Integer admins = jdbc.queryForObject(
                "SELECT COUNT(*) FROM flowforge_app_user WHERE role = 'ADMIN'", Integer.class);
        if (admins != null && admins > 0) {
            return;
        }

        String username = System.getenv("FLOWFORGE_ADMIN_USERNAME");
        String password = System.getenv("FLOWFORGE_ADMIN_PASSWORD");
        if (username == null || username.isBlank()
                || password == null || password.length() < 12) {
            throw new IllegalStateException(
                    "No ADMIN user exists. Set FLOWFORGE_ADMIN_USERNAME and "
                            + "FLOWFORGE_ADMIN_PASSWORD (at least 12 characters) to bootstrap one.");
        }

        jdbc.update("""
                INSERT INTO flowforge_app_user (username, password_hash, role, enabled)
                VALUES (?, ?, 'ADMIN', TRUE)
                ON CONFLICT (username) DO UPDATE SET
                    password_hash = EXCLUDED.password_hash, role = 'ADMIN', enabled = TRUE
                """, username.trim(), passwordEncoder.encode(password));
    }
}
