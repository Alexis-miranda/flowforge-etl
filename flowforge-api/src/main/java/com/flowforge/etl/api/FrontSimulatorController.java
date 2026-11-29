package com.flowforge.etl.api;

import org.springframework.http.HttpStatus;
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

    @PostMapping("/receipts")
    @ResponseStatus(HttpStatus.CREATED)
    public FrontSimulatorService.Receipt receive(@RequestBody ReceiveRequest request) {
        return simulator.receive(request == null ? null : request.sourceFile());
    }

    public record ReceiveRequest(String sourceFile) { }
}
