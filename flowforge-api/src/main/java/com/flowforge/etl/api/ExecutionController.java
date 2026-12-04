package com.flowforge.etl.api;

import com.flowforge.etl.application.request.PipelineExecutionRequest;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class ExecutionController {

    private static final int MAX_UPLOAD_BYTES = 25 * 1024 * 1024;

    private final ExecutionRequestService requestService;
    private final ExecutionQueryService queryService;
    private final SourceRegistryService sourceRegistryService;
    private final Path uploadDirectory;
    private final Path outputDirectory;
    private final String backOfficeCode;

    public ExecutionController(
            ExecutionRequestService requestService,
            ExecutionQueryService queryService,
            SourceRegistryService sourceRegistryService,
            @Value("${flowforge.api.upload-dir}") String uploadDirectory,
            @Value("${flowforge.api.output-dir}") String outputDirectory,
            @Value("${flowforge.api.back-office-code}") String backOfficeCode) {
        this.requestService = requestService;
        this.queryService = queryService;
        this.sourceRegistryService = sourceRegistryService;
        this.uploadDirectory = Path.of(uploadDirectory).toAbsolutePath().normalize();
        this.outputDirectory = Path.of(outputDirectory).toAbsolutePath().normalize();
        this.backOfficeCode = backOfficeCode;
    }

    @GetMapping("/auth/me")
    public Map<String, Object> currentUser(Authentication authentication) {
        return Map.of("username", authentication.getName(),
                "roles", authentication.getAuthorities().stream()
                        .map(authority -> authority.getAuthority().replace("ROLE_", ""))
                        .toList());
    }

    @GetMapping("/executions")
    public Object recent(@RequestParam(name = "limit", defaultValue = "25") int limit) {
        if (limit < 1 || limit > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Limit must be between 1 and 100");
        }
        return queryService.findRecent(limit);
    }

    @PostMapping("/executions")
    public ResponseEntity<SubmissionResponse> submit(@RequestBody CreateExecutionRequest payload) {
        if (payload == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Request body is required");
        }
        PipelineExecutionRequest accepted =
                requestService.submit(payload.pipelineType(), payload.parameters());
        return ResponseEntity.accepted()
                .header(HttpHeaders.LOCATION, "/api/executions/" + accepted.executionId())
                .body(new SubmissionResponse(accepted.executionId().toString(), "QUEUED",
                        accepted.pipelineType(), accepted.requestedAt()));
    }

    @PostMapping(value = "/uploads", consumes = MediaType.ALL_VALUE)
    public ResponseEntity<SubmissionResponse> upload(
            @RequestHeader("X-File-Name") String rawName,
            @RequestHeader(name = "X-Source-Code", required = false) String requestedSourceCode,
            HttpServletRequest request) throws IOException {
        String fileName = URLDecoder.decode(rawName, StandardCharsets.UTF_8);
        if (fileName.isBlank() || !fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".csv")
                || fileName.contains("/") || fileName.contains("\\")
                || fileName.equals(".") || fileName.equals("..")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Only CSV files with a valid filename are accepted");
        }

        SourceRegistryService.SourceConfiguration source = requestedSourceCode == null
                || requestedSourceCode.isBlank()
                ? null : sourceRegistryService.requireEnabledCashSource(requestedSourceCode);
        if (source != null && !fileName.toLowerCase(java.util.Locale.ROOT)
                .endsWith(source.fileExtension().toLowerCase(java.util.Locale.ROOT))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Filename extension does not match the selected source");
        }

        byte[] body = request.getInputStream().readNBytes(MAX_UPLOAD_BYTES + 1);
        if (body.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uploaded CSV must not be empty");
        }
        if (body.length > MAX_UPLOAD_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                    "CSV exceeds the 25 MiB upload limit");
        }

        Files.createDirectories(uploadDirectory);
        Files.createDirectories(outputDirectory);
        Path storedFile = uploadDirectory.resolve(UUID.randomUUID() + "-" + fileName).normalize();
        if (!storedFile.startsWith(uploadDirectory)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid filename");
        }

        Files.write(storedFile, body);
        try {
            String resolvedBackOfficeCode = source == null
                    ? backOfficeCode : source.sourceCode();
            PipelineExecutionRequest accepted = requestService.submit("cash", Map.of(
                    "input", storedFile.toString(),
                    "backOfficeCode", resolvedBackOfficeCode,
                    "outputDirectory", outputDirectory.toString(),
                    "sourceFile", fileName,
                    "delimiter", source == null ? "," : source.delimiter(),
                    "hasHeader", Boolean.toString(source == null || source.hasHeader()),
                    "sourceCode", source == null ? "LEGACY" : source.sourceCode()));
            return ResponseEntity.accepted()
                    .header(HttpHeaders.LOCATION, "/api/executions/" + accepted.executionId())
                    .body(new SubmissionResponse(accepted.executionId().toString(), "QUEUED",
                            accepted.pipelineType(), accepted.requestedAt()));
        } catch (RuntimeException failure) {
            Files.deleteIfExists(storedFile);
            throw failure;
        }
    }

    @GetMapping("/executions/{id}")
    public Object status(@PathVariable("id") UUID id) {
        return queryService.findStatus(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Execution request not found"));
    }

    @GetMapping("/executions/{id}/steps")
    public Object steps(@PathVariable("id") UUID id) {
        return queryService.findSteps(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Execution request not found"));
    }

    @GetMapping("/executions/{id}/cash-records")
    public Object cashRecords(@PathVariable("id") UUID id) {
        return queryService.findCashRecords(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Execution request not found"));
    }

    @GetMapping("/executions/{id}/rejected-records")
    public Object rejectedRecords(@PathVariable("id") UUID id) {
        return queryService.findRejectedRecords(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Execution request not found"));
    }

    public record CreateExecutionRequest(String pipelineType, Map<String, String> parameters) { }
    public record SubmissionResponse(String executionId, String status,
                                     String pipelineType, java.time.Instant requestedAt) { }
}
