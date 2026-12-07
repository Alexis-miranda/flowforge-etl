package com.flowforge.etl.api.front;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Receives persisted FRONT artifacts in the local simulated receiver. */
@Service
public class FrontSimulatorService {
    private static final Set<String> REQUIRED_COLUMNS =
            Set.of("accountCode", "currency", "amount");
    private static final Set<String> ALLOWED_CURRENCIES =
            Set.of("EUR", "USD", "GBP", "CHF", "JPY", "CAD", "AUD");

    private final JdbcTemplate jdbc;

    public FrontSimulatorService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public Receipt receive(String sourceFile) {
        if (sourceFile == null || sourceFile.isBlank() || sourceFile.length() > 260) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid sourceFile is required");
        }

        List<Map<String, Object>> deliveries = jdbc.queryForList("""
                SELECT sourcefile, backofficecode, outputfilename, csvpayload,
                       payloadsha256, deliverystatus, publishedpath
                FROM public.cashoutputdelivery
                WHERE sourcefile = ?
                """, sourceFile);
        if (deliveries.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "FRONT output delivery not found");
        }

        Map<String, Object> delivery = deliveries.get(0);
        if (!"PUBLISHED".equals(delivery.get("deliverystatus"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "FRONT output has not been published");
        }

        byte[] payload = (byte[]) delivery.get("csvpayload");
        String expectedHash = ((String) delivery.get("payloadsha256")).trim();
        String actualHash = sha256(payload);
        if (!MessageDigest.isEqual(expectedHash.getBytes(StandardCharsets.US_ASCII),
                actualHash.getBytes(StandardCharsets.US_ASCII))) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Stored FRONT payload checksum does not match");
        }

        List<Receipt> previous = jdbc.query("""
                SELECT acknowledgement_id, sourcefile, backofficecode, outputfilename,
                       payloadsha256, receiverstatus, recordcount, acceptedcount,
                       rejectedcount, rejectionreason, receivedat
                FROM public.frontsimulatorreceipt
                WHERE sourcefile = ? AND payloadsha256 = ?
                """, (rs, row) -> new Receipt(
                rs.getObject("acknowledgement_id", UUID.class).toString(),
                rs.getString("sourcefile"), rs.getString("backofficecode"),
                rs.getString("outputfilename"), rs.getString("payloadsha256"),
                rs.getString("receiverstatus"), rs.getInt("recordcount"),
                rs.getInt("acceptedcount"), rs.getInt("rejectedcount"),
                rs.getString("rejectionreason"), rs.getTimestamp("receivedat").toInstant()),
                sourceFile, actualHash);
        if (!previous.isEmpty()) return previous.get(0);

        Validation validation = validate(payload);
        UUID acknowledgementId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO public.frontsimulatorreceipt
                    (acknowledgement_id, sourcefile, backofficecode, outputfilename,
                     payloadsha256, receiverstatus, recordcount, acceptedcount,
                     rejectedcount, rejectionreason)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, acknowledgementId, sourceFile, delivery.get("backofficecode"),
                delivery.get("outputfilename"), actualHash, validation.status(),
                validation.total(), validation.accepted(), validation.rejected(),
                validation.reason());

        return new Receipt(acknowledgementId.toString(), sourceFile,
                (String) delivery.get("backofficecode"),
                (String) delivery.get("outputfilename"), actualHash,
                validation.status(), validation.total(), validation.accepted(),
                validation.rejected(), validation.reason(), Instant.now());
    }


    public Receipt findReceipt(String acknowledgementId) {
        UUID id;
        try {
            id = UUID.fromString(acknowledgementId);
        } catch (RuntimeException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid acknowledgementId");
        }
        List<Receipt> matches = jdbc.query("""
                SELECT acknowledgement_id, sourcefile, backofficecode, outputfilename,
                       payloadsha256, receiverstatus, recordcount, acceptedcount,
                       rejectedcount, rejectionreason, receivedat
                FROM public.frontsimulatorreceipt
                WHERE acknowledgement_id = ?
                """, (rs, row) -> new Receipt(
                rs.getObject("acknowledgement_id", UUID.class).toString(),
                rs.getString("sourcefile"), rs.getString("backofficecode"),
                rs.getString("outputfilename"), rs.getString("payloadsha256"),
                rs.getString("receiverstatus"), rs.getInt("recordcount"),
                rs.getInt("acceptedcount"), rs.getInt("rejectedcount"),
                rs.getString("rejectionreason"), rs.getTimestamp("receivedat").toInstant()), id);
        if (matches.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "FRONT receipt not found");
        }
        return matches.get(0);
    }

    public DownloadedArtifact download(String acknowledgementId) {
        UUID id;
        try {
            id = UUID.fromString(acknowledgementId);
        } catch (RuntimeException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid acknowledgementId");
        }
        List<DownloadedArtifact> files = jdbc.query("""
                SELECT d.outputfilename, d.csvpayload, d.payloadsha256
                FROM public.frontsimulatorreceipt r
                JOIN public.cashoutputdelivery d
                  ON d.sourcefile = r.sourcefile AND d.payloadsha256 = r.payloadsha256
                WHERE r.acknowledgement_id = ?
                """, (rs, row) -> new DownloadedArtifact(
                rs.getString("outputfilename"), rs.getBytes("csvpayload"),
                rs.getString("payloadsha256")), id);
        if (files.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "FRONT CSV artifact not found");
        }
        DownloadedArtifact artifact = files.get(0);
        String actualHash = sha256(artifact.content());
        if (!MessageDigest.isEqual(artifact.sha256().getBytes(StandardCharsets.US_ASCII),
                actualHash.getBytes(StandardCharsets.US_ASCII))) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Published FRONT CSV checksum does not match");
        }
        return artifact;
    }

    public record DownloadedArtifact(String fileName, byte[] content, String sha256) { }

    public List<Receipt> recent(int limit) {
        if (limit < 1 || limit > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Limit must be between 1 and 100");
        }
        return jdbc.query("""
                SELECT acknowledgement_id, sourcefile, backofficecode, outputfilename,
                       payloadsha256, receiverstatus, recordcount, acceptedcount,
                       rejectedcount, rejectionreason, receivedat
                FROM public.frontsimulatorreceipt
                ORDER BY receivedat DESC
                LIMIT ?
                """, (rs, row) -> new Receipt(
                rs.getObject("acknowledgement_id", UUID.class).toString(),
                rs.getString("sourcefile"), rs.getString("backofficecode"),
                rs.getString("outputfilename"), rs.getString("payloadsha256"),
                rs.getString("receiverstatus"), rs.getInt("recordcount"),
                rs.getInt("acceptedcount"), rs.getInt("rejectedcount"),
                rs.getString("rejectionreason"), rs.getTimestamp("receivedat").toInstant()),
                limit);
    }

    private Validation validate(byte[] payload) {
        try (CSVParser parser = CSVParser.parse(new String(payload, StandardCharsets.UTF_8),
                CSVFormat.RFC4180.builder().setHeader().setSkipHeaderRecord(true).get())) {
            Set<String> headers = parser.getHeaderMap().keySet();
            if (!headers.containsAll(REQUIRED_COLUMNS)) {
                return Validation.rejected(0, "Missing required FRONT columns: "
                        + REQUIRED_COLUMNS.stream().filter(c -> !headers.contains(c)).toList());
            }
            int total = 0;
            int accepted = 0;
            String firstError = null;
            for (CSVRecord row : parser) {
                total++;
                String account = row.get("accountCode");
                String currency = row.get("currency").trim().toUpperCase(Locale.ROOT);
                String amount = row.get("amount").trim();
                String error = null;
                if (account == null || account.isBlank()) error = "Missing accountCode";
                else if (!ALLOWED_CURRENCIES.contains(currency)) error = "Unsupported currency: " + currency;
                else {
                    try {
                        if (new BigDecimal(amount).signum() < 0) error = "Amount must be zero or positive";
                    } catch (NumberFormatException exception) {
                        error = "Invalid amount";
                    }
                }
                if (error == null) accepted++;
                else if (firstError == null) firstError = "Row " + row.getRecordNumber() + ": " + error;
            }
            if (total == 0) return Validation.rejected(0, "FRONT file contains no data records");
            return new Validation(firstError == null ? "ACCEPTED" : "REJECTED",
                    total, accepted, total - accepted, firstError);
        } catch (IOException | IllegalArgumentException exception) {
            return Validation.rejected(0, "Malformed FRONT CSV: " + exception.getMessage());
        }
    }

    private String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private record Validation(String status, int total, int accepted, int rejected, String reason) {
        static Validation rejected(int total, String reason) {
            return new Validation("REJECTED", total, 0, total, reason);
        }
    }

    public record Receipt(String acknowledgementId, String sourceFile, String backOfficeCode,
                          String outputFileName, String payloadSha256, String status,
                          int recordCount, int acceptedCount, int rejectedCount,
                          String rejectionReason, Instant receivedAt) { }
}
