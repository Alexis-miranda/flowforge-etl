package com.flowforge.etl.api.user;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import com.flowforge.etl.api.security.SecurityConfiguration;

/**
 * User administration. Every endpoint is ADMIN-only (see SecurityConfiguration) except
 * changing a password, which a user may also do for their own account.
 */
@RestController
@RequestMapping("/api/users")
public class UserAdministrationController {

    private final UserAdministrationService users;
    private final String demoUsername;

    public UserAdministrationController(
            UserAdministrationService users,
            @Value("${flowforge.demo.username:}") String demoUsername) {
        this.users = users;
        this.demoUsername = demoUsername == null ? "" : demoUsername.trim();
    }

    @GetMapping
    public List<UserAdministrationService.UserAccount> list() {
        return users.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserAdministrationService.UserAccount create(@RequestBody CreateUserRequest request) {
        return users.create(request.username(), request.password(), request.role());
    }

    @PatchMapping("/{username}/enabled")
    public UserAdministrationService.UserAccount setEnabled(
            @PathVariable("username") String username, @RequestBody SetEnabledRequest request) {
        if (request.enabled() == null) {
            throw new IllegalArgumentException("enabled is required");
        }
        return users.setEnabled(username, request.enabled());
    }

    @PatchMapping("/{username}")
    public UserAdministrationService.UserAccount setRole(
            @PathVariable("username") String username, @RequestBody SetRoleRequest request) {
        return users.setRole(username, request.role());
    }

    @PutMapping("/{username}/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(
            @PathVariable("username") String username,
            @RequestBody ChangePasswordRequest request,
            Authentication authentication) {
        boolean admin = authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
        if (!admin && !authentication.getName().equals(username)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Only an ADMIN can change another user's password");
        }
        // The public demo account is shared by every visitor: one of them must not be able
        // to lock the others out by changing its password.
        if (!admin && !demoUsername.isEmpty() && demoUsername.equals(username)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "The shared demo account cannot change its password");
        }
        users.changePassword(username, request.password());
    }

    public record CreateUserRequest(String username, String password, String role) { }
    public record SetEnabledRequest(Boolean enabled) { }
    public record SetRoleRequest(String role) { }
    public record ChangePasswordRequest(String password) { }
}
