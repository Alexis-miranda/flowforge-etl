package com.flowforge.etl.api;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/users")
public class UserAdministrationController {

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;

    public UserAdministrationController(JdbcTemplate jdbc, PasswordEncoder passwordEncoder) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
    }

    @GetMapping
    public List<Map<String, Object>> listUsers() {
        return jdbc.query("""
                SELECT username, role, enabled, created_at
                FROM flowforge_app_user
                ORDER BY username
                """, (rs, row) -> Map.of(
                "username", rs.getString("username"),
                "role", rs.getString("role"),
                "enabled", rs.getBoolean("enabled"),
                "createdAt", rs.getTimestamp("created_at").toInstant()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, String> createUser(@RequestBody CreateUserRequest request) {
        if (request == null || request.username() == null
                || !request.username().matches("[A-Za-z0-9._-]{3,100}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Username must be 3-100 characters: letters, numbers, dot, underscore or hyphen");
        }
        if (request.password() == null || request.password().length() < 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Password must contain at least 12 characters");
        }
        if (!"ADMIN".equals(request.role()) && !"VIEWER".equals(request.role())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Role must be ADMIN or VIEWER");
        }
        try {
            jdbc.update("""
                    INSERT INTO flowforge_app_user (username, password_hash, role, enabled)
                    VALUES (?, ?, ?, TRUE)
                    """, request.username(), passwordEncoder.encode(request.password()), request.role());
        } catch (org.springframework.dao.DuplicateKeyException duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username already exists");
        }
        return Map.of("username", request.username(), "role", request.role());
    }

    @PatchMapping("/{username}/enabled")
    public Map<String, Object> setEnabled(
            @PathVariable("username") String username, @RequestBody SetEnabledRequest request) {
        if (request == null || request.enabled() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "enabled is required");
        }
        if (!request.enabled()) {
            Integer targetIsEnabledAdmin = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM flowforge_app_user
                    WHERE username = ? AND role = 'ADMIN' AND enabled = TRUE
                    """, Integer.class, username);
            Integer otherEnabledAdmins = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM flowforge_app_user
                    WHERE role = 'ADMIN' AND enabled = TRUE AND username <> ?
                    """, Integer.class, username);
            if (targetIsEnabledAdmin != null && targetIsEnabledAdmin > 0
                    && (otherEnabledAdmins == null || otherEnabledAdmins == 0)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Cannot disable the last enabled ADMIN account");
            }
        }
        int updated = jdbc.update(
                "UPDATE flowforge_app_user SET enabled = ? WHERE username = ?",
                request.enabled(), username);
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        }
        return Map.of("username", username, "enabled", request.enabled());
    }

    public record CreateUserRequest(String username, String password, String role) { }
    public record SetEnabledRequest(Boolean enabled) { }
}
