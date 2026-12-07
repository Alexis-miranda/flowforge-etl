package com.flowforge.etl.api.source;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/sources")
public class SourceRegistryController {

    private static final Pattern SOURCE_CODE = Pattern.compile("[A-Z0-9_-]{2,30}");
    private static final Pattern FORMAT_CODE = Pattern.compile("[A-Z0-9_-]{2,40}");

    private final JdbcTemplate jdbc;

    public SourceRegistryController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public List<Map<String, Object>> listSources() {
        return jdbc.query("""
                SELECT source_code, display_name, country_code, functional_area,
                       format_code, file_extension, delimiter, has_header,
                       enabled, created_at, updated_at
                FROM flowforge_source_registry
                ORDER BY source_code
                """, (rs, row) -> Map.ofEntries(
                Map.entry("sourceCode", rs.getString("source_code")),
                Map.entry("displayName", rs.getString("display_name")),
                Map.entry("countryCode", rs.getString("country_code")),
                Map.entry("functionalArea", rs.getString("functional_area")),
                Map.entry("formatCode", rs.getString("format_code")),
                Map.entry("fileExtension", rs.getString("file_extension")),
                Map.entry("delimiter", rs.getString("delimiter")),
                Map.entry("hasHeader", rs.getBoolean("has_header")),
                Map.entry("enabled", rs.getBoolean("enabled")),
                Map.entry("createdAt", rs.getTimestamp("created_at").toInstant()),
                Map.entry("updatedAt", rs.getTimestamp("updated_at").toInstant())));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createSource(@RequestBody CreateSourceRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Source details are required");
        }

        String sourceCode = normalized(request.sourceCode());
        String displayName = requiredText(request.displayName(), "displayName", 120);
        String countryCode = normalized(request.countryCode());
        String functionalArea = normalized(request.functionalArea());
        String formatCode = normalized(request.formatCode());
        String fileExtension = normalized(request.fileExtension()).toLowerCase(java.util.Locale.ROOT);
        String delimiter = request.delimiter();

        if (!SOURCE_CODE.matcher(sourceCode).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "sourceCode must contain 2-30 uppercase letters, numbers, '_' or '-'");
        }
        if (!countryCode.matches("[A-Z]{2}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "countryCode must be a two-letter ISO country code");
        }
        if (!"CASH".equals(functionalArea)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Only the CASH functional area is supported in this MVP");
        }
        if (!FORMAT_CODE.matcher(formatCode).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid formatCode");
        }
        if (!".csv".equals(fileExtension)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Only .csv source files are supported by the current CASH pipeline");
        }
        if (delimiter == null || delimiter.length() != 1
                || delimiter.charAt(0) == '\r' || delimiter.charAt(0) == '\n'
                || delimiter.charAt(0) == '"') {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "delimiter must be one printable character other than a quote");
        }
        if (request.hasHeader() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "hasHeader is required");
        }

        try {
            jdbc.update("""
                    INSERT INTO flowforge_source_registry
                        (source_code, display_name, country_code, functional_area,
                         format_code, file_extension, delimiter, has_header, enabled)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, TRUE)
                    """, sourceCode, displayName, countryCode, functionalArea,
                    formatCode, fileExtension, delimiter, request.hasHeader());
        } catch (DuplicateKeyException duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Source code already exists");
        }

        return Map.of(
                "sourceCode", sourceCode,
                "displayName", displayName,
                "countryCode", countryCode,
                "functionalArea", functionalArea,
                "formatCode", formatCode,
                "fileExtension", fileExtension,
                "delimiter", delimiter,
                "hasHeader", request.hasHeader(),
                "enabled", true);
    }

    @PatchMapping("/{sourceCode}/enabled")
    public Map<String, Object> setEnabled(
            @PathVariable String sourceCode, @RequestBody SetEnabledRequest request) {
        String code = normalized(sourceCode);
        if (!SOURCE_CODE.matcher(code).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid sourceCode");
        }
        if (request == null || request.enabled() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "enabled is required");
        }

        int updated = jdbc.update("""
                UPDATE flowforge_source_registry
                SET enabled = ?, updated_at = CURRENT_TIMESTAMP
                WHERE source_code = ?
                """, request.enabled(), code);
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Source not found");
        }
        return Map.of("sourceCode", code, "enabled", request.enabled());
    }

    private static String normalized(String value) {
        return value == null ? "" : value.trim().toUpperCase(java.util.Locale.ROOT);
    }

    private static String requiredText(String value, String field, int maxLength) {
        if (value == null || value.isBlank() || value.trim().length() > maxLength) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    field + " is required and must not exceed " + maxLength + " characters");
        }
        return value.trim();
    }

    public record CreateSourceRequest(
            String sourceCode,
            String displayName,
            String countryCode,
            String functionalArea,
            String formatCode,
            String fileExtension,
            String delimiter,
            Boolean hasHeader) { }

    public record SetEnabledRequest(Boolean enabled) { }
}
