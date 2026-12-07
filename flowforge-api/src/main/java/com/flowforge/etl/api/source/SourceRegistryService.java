package com.flowforge.etl.api.source;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** Resolves operational source configuration for file submissions. */
@Service
public class SourceRegistryService {

    private final JdbcTemplate jdbc;

    public SourceRegistryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public SourceConfiguration requireEnabledCashSource(String sourceCode) {
        if (sourceCode == null || !sourceCode.matches("[A-Za-z0-9_-]{2,30}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid source code");
        }

        List<SourceConfiguration> sources = jdbc.query("""
                SELECT source_code, file_extension, delimiter, has_header, enabled
                FROM flowforge_source_registry
                WHERE source_code = ?
                  AND functional_area = 'CASH'
                """, (rs, row) -> new SourceConfiguration(
                rs.getString("source_code"),
                rs.getString("file_extension"),
                rs.getString("delimiter"),
                rs.getBoolean("has_header"),
                rs.getBoolean("enabled")), sourceCode.toUpperCase(java.util.Locale.ROOT));

        if (sources.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Source not found");
        }
        SourceConfiguration source = sources.get(0);
        if (!source.enabled()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Source is disabled");
        }
        if (!".csv".equalsIgnoreCase(source.fileExtension())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "The selected source does not use the supported CSV format");
        }
        return source;
    }

    public record SourceConfiguration(
            String sourceCode, String fileExtension, String delimiter,
            boolean hasHeader, boolean enabled) { }
}
