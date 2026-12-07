package com.flowforge.etl.api.upload;

import com.flowforge.etl.application.request.PipelineExecutionRequest;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * The way to start an execution: upload the raw CSV bytes. The request is queued and
 * {@code 202 Accepted} points at the execution to poll.
 */
@RestController
@RequestMapping("/api/uploads")
public class UploadController {

    private final CsvUploadService uploadService;

    public UploadController(CsvUploadService uploadService) {
        this.uploadService = uploadService;
    }

    @PostMapping(consumes = MediaType.ALL_VALUE)
    public ResponseEntity<SubmissionResponse> upload(
            @RequestHeader("X-File-Name") String rawName,
            @RequestHeader(name = "X-Source-Code", required = false) String sourceCode,
            HttpServletRequest request) throws IOException {
        PipelineExecutionRequest accepted = uploadService.upload(
                URLDecoder.decode(rawName, StandardCharsets.UTF_8), sourceCode, request.getInputStream());
        return ResponseEntity.accepted()
                .header(HttpHeaders.LOCATION, "/api/executions/" + accepted.executionId())
                .body(new SubmissionResponse(accepted.executionId().toString(), "QUEUED",
                        accepted.pipelineType(), accepted.requestedAt()));
    }

    public record SubmissionResponse(
            String executionId, String status, String pipelineType, Instant requestedAt) {
    }
}
