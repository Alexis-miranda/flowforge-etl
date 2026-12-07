package com.flowforge.etl.api.front;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FrontSimulatorServiceTest {
    @Test
    void receivesPublishedCsvAndPersistsAcceptedAcknowledgement() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        byte[] payload = ("accountCode,currency,amount\r\n"
                + "ES001,EUR,150.50\r\nES002,CHF,25.00\r\n")
                .getBytes(StandardCharsets.UTF_8);
        String hash = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(payload));
        when(jdbc.queryForList(anyString(), eq("test.csv"))).thenReturn(List.of(Map.of(
                "sourcefile", "test.csv", "backofficecode", "TEST",
                "outputfilename", "newcash_TEST.csv", "csvpayload", payload,
                "payloadsha256", hash, "deliverystatus", "PUBLISHED",
                "publishedpath", "/tmp/newcash_TEST.csv")));
        when(jdbc.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class),
                eq("test.csv"), eq(hash))).thenReturn(List.of());
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        FrontSimulatorService.Receipt receipt =
                new FrontSimulatorService(jdbc).receive("test.csv");

        assertEquals("ACCEPTED", receipt.status());
        assertEquals(2, receipt.recordCount());
        assertEquals(2, receipt.acceptedCount());
        assertEquals(0, receipt.rejectedCount());
        assertEquals(hash, receipt.payloadSha256());
        verify(jdbc).update(anyString(), any(Object[].class));
    }

    @Test
    void rejectsRowsWithInvalidAmount() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        byte[] payload = ("accountCode,currency,amount\r\n"
                + "ES001,EUR,not-a-number\r\n").getBytes(StandardCharsets.UTF_8);
        String hash = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(payload));
        when(jdbc.queryForList(anyString(), eq("bad.csv"))).thenReturn(List.of(Map.of(
                "sourcefile", "bad.csv", "backofficecode", "TEST",
                "outputfilename", "newcash_TEST.csv", "csvpayload", payload,
                "payloadsha256", hash, "deliverystatus", "PUBLISHED",
                "publishedpath", "/tmp/newcash_TEST.csv")));
        when(jdbc.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class),
                eq("bad.csv"), eq(hash))).thenReturn(List.of());
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        FrontSimulatorService.Receipt receipt =
                new FrontSimulatorService(jdbc).receive("bad.csv");

        assertEquals("REJECTED", receipt.status());
        assertEquals(1, receipt.recordCount());
        assertEquals(0, receipt.acceptedCount());
        assertEquals(1, receipt.rejectedCount());
        assertTrue(receipt.rejectionReason().contains("Invalid amount"));
    }
}
