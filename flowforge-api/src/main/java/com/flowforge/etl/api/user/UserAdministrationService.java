package com.flowforge.etl.api.user;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * API user accounts. They exist only to authenticate API callers, so they live in the API
 * module rather than behind an application port.
 *
 * <p>Changes that could leave no enabled ADMIN lock the enabled ADMIN rows first
 * ({@code SELECT ... FOR UPDATE}), so two concurrent requests cannot each remove one of the
 * last two administrators.</p>
 */
public class UserAdministrationService {

    static final int MIN_PASSWORD_LENGTH = 12;
    private static final Set<String> ROLES = Set.of("ADMIN", "VIEWER");

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;

    public UserAdministrationService(JdbcTemplate jdbc, PasswordEncoder passwordEncoder) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
    }

    public List<UserAccount> list() {
        return jdbc.query("""
                SELECT username, role, enabled, created_at
                FROM flowforge_app_user
                ORDER BY username
                """, (rs, row) -> new UserAccount(
                rs.getString("username"),
                rs.getString("role"),
                rs.getBoolean("enabled"),
                rs.getTimestamp("created_at").toInstant()));
    }

    public UserAccount create(String username, String password, String role) {
        if (username == null || !username.matches("[A-Za-z0-9._-]{3,100}")) {
            throw new IllegalArgumentException(
                    "Username must be 3-100 characters: letters, numbers, dot, underscore or hyphen");
        }
        requireValidPassword(password);
        requireValidRole(role);
        try {
            jdbc.update("""
                    INSERT INTO flowforge_app_user (username, password_hash, role, enabled)
                    VALUES (?, ?, ?, TRUE)
                    """, username, passwordEncoder.encode(password), role);
        } catch (DuplicateKeyException duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username already exists");
        }
        return find(username);
    }

    @Transactional
    public UserAccount setEnabled(String username, boolean enabled) {
        UserAccount current = find(username);
        if (!enabled && current.isEnabledAdmin()) {
            requireAnotherEnabledAdmin(username, "Cannot disable the last enabled ADMIN account");
        }
        jdbc.update("UPDATE flowforge_app_user SET enabled = ? WHERE username = ?", enabled, username);
        return find(username);
    }

    @Transactional
    public UserAccount setRole(String username, String role) {
        requireValidRole(role);
        UserAccount current = find(username);
        if (!"ADMIN".equals(role) && current.isEnabledAdmin()) {
            requireAnotherEnabledAdmin(username, "Cannot remove the ADMIN role from the last enabled ADMIN");
        }
        jdbc.update("UPDATE flowforge_app_user SET role = ? WHERE username = ?", role, username);
        return find(username);
    }

    public void changePassword(String username, String newPassword) {
        requireValidPassword(newPassword);
        int updated = jdbc.update("UPDATE flowforge_app_user SET password_hash = ? WHERE username = ?",
                passwordEncoder.encode(newPassword), username);
        if (updated == 0) {
            throw notFound();
        }
    }

    private void requireAnotherEnabledAdmin(String username, String message) {
        List<String> enabledAdmins = jdbc.queryForList("""
                SELECT username FROM flowforge_app_user
                WHERE role = 'ADMIN' AND enabled = TRUE
                FOR UPDATE
                """, String.class);
        if (enabledAdmins.stream().noneMatch(admin -> !admin.equals(username))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, message);
        }
    }

    private UserAccount find(String username) {
        List<UserAccount> users = jdbc.query("""
                SELECT username, role, enabled, created_at
                FROM flowforge_app_user WHERE username = ?
                """, (rs, row) -> new UserAccount(
                rs.getString("username"),
                rs.getString("role"),
                rs.getBoolean("enabled"),
                rs.getTimestamp("created_at").toInstant()), username);
        if (users.isEmpty()) {
            throw notFound();
        }
        return users.getFirst();
    }

    private static void requireValidPassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException(
                    "Password must contain at least " + MIN_PASSWORD_LENGTH + " characters");
        }
    }

    private static void requireValidRole(String role) {
        if (!ROLES.contains(role)) {
            throw new IllegalArgumentException("Role must be ADMIN or VIEWER");
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
    }

    public record UserAccount(String username, String role, boolean enabled, Instant createdAt) {
        boolean isEnabledAdmin() {
            return enabled && "ADMIN".equals(role);
        }
    }
}
