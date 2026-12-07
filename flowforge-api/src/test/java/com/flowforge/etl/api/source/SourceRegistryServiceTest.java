package com.flowforge.etl.api.source;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SourceRegistryServiceTest {

    @Test
    void resolvesEnabledSourceAndNormalizesItsCode() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(anyString(), ArgumentMatchers.<RowMapper<SourceRegistryService.SourceConfiguration>>any(),
                eq("BNYM"))).thenReturn(List.of(new SourceRegistryService.SourceConfiguration(
                "BNYM", ".csv", ";", false, true)));

        var source = new SourceRegistryService(jdbc).requireEnabledCashSource("bnym");

        assertEquals("BNYM", source.sourceCode());
        assertEquals(";", source.delimiter());
        assertFalse(source.hasHeader());
        verify(jdbc).query(anyString(),
                ArgumentMatchers.<RowMapper<SourceRegistryService.SourceConfiguration>>any(),
                eq("BNYM"));
    }

    @Test
    void rejectsUnknownSource() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(anyString(), ArgumentMatchers.<RowMapper<SourceRegistryService.SourceConfiguration>>any(),
                eq("UNKNOWN"))).thenReturn(List.of());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> new SourceRegistryService(jdbc).requireEnabledCashSource("UNKNOWN"));

        assertEquals(404, error.getStatusCode().value());
    }

    @Test
    void rejectsDisabledSource() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(anyString(), ArgumentMatchers.<RowMapper<SourceRegistryService.SourceConfiguration>>any(),
                eq("BNYM"))).thenReturn(List.of(new SourceRegistryService.SourceConfiguration(
                "BNYM", ".csv", ",", true, false)));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> new SourceRegistryService(jdbc).requireEnabledCashSource("BNYM"));

        assertEquals(409, error.getStatusCode().value());
    }
}
