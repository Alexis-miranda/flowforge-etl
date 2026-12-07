package com.flowforge.etl.api.front;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** HTTP facade for the synthetic FRONT receiver. */
@RestController
@RequestMapping("/api/front")
public class FrontSimulatorController {
    private final FrontSimulatorService simulator;

    public FrontSimulatorController(FrontSimulatorService simulator) {
        this.simulator = simulator;
    }

    @GetMapping("/receipts")
    public List<FrontSimulatorService.Receipt> recent(
            @RequestParam(name = "limit", defaultValue = "25") int limit) {
        return simulator.recent(limit);
    }

    @GetMapping("/receipts/{acknowledgementId}")
    public FrontSimulatorService.Receipt detail(@PathVariable("acknowledgementId") String acknowledgementId) {
        return simulator.findReceipt(acknowledgementId);
    }

    @GetMapping("/receipts/{acknowledgementId}/file")
    public ResponseEntity<byte[]> download(@PathVariable("acknowledgementId") String acknowledgementId) {
        FrontSimulatorService.DownloadedArtifact artifact = simulator.download(acknowledgementId);
        String safeFileName = artifact.fileName().replaceAll("[\\r\\n\\\"]", "_");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + safeFileName + "\"")
                .header("X-Content-SHA256", artifact.sha256())
                .body(artifact.content());
    }

    @PostMapping("/receipts")
    @ResponseStatus(HttpStatus.CREATED)
    public FrontSimulatorService.Receipt receive(@RequestBody ReceiveRequest request) {
        return simulator.receive(request == null ? null : request.sourceFile());
    }

    public record ReceiveRequest(String sourceFile) { }
}
