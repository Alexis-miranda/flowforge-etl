package com.flowforge.etl.api.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ApiUserDetailsService implements UserDetailsService {

    private final JdbcTemplate jdbc;

    public ApiUserDetailsService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        List<UserDetails> users = jdbc.query("""
                SELECT username, password_hash, enabled, role
                FROM flowforge_app_user
                WHERE username = ?
                """, (rs, row) -> User.withUsername(rs.getString("username"))
                .password(rs.getString("password_hash"))
                .disabled(!rs.getBoolean("enabled"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + rs.getString("role")))
                .build(), username);
        if (users.isEmpty()) {
            throw new UsernameNotFoundException("User not found");
        }
        return users.get(0);
    }
}
