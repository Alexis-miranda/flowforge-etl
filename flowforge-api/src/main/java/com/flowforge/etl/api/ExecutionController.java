package com.flowforge.etl.api;

import com.flowforge.etl.application.query.ExecutionSearchCriteria;
import com.flowforge.etl.application.query.ExecutionStatistics;
import com.flowforge.etl.application.query.ExecutionSummary;
import com.flowforge.etl.application.query.GetExecutionStatistics;
import com.flowforge.etl.application.query.Page;
import com.flowforge.etl.application.query.SearchExecutions;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

/** Read-only execution endpoints. Requests are created through {@code POST /api/uploads}. */
@RestController
@RequestMapping("/api/executions")
public class ExecutionController {

    private final SearchExecutions searchExecutions;
    private final GetExecutionStatistics executionStatistics;
    private final ExecutionQueryService queryService;

    public ExecutionController(
            SearchExecutions searchExecutions,
            GetExecutionStatistics executionStatistics,
            ExecutionQueryService queryService) {
        this.searchExecutions = searchExecutions;
        this.executionStatistics = executionStatistics;
        this.queryService = queryService;
    }

    /** History, newest request first: {@code ?status&pipeline&from&to&page=0&size=20}. */
    @GetMapping
    public Page<ExecutionSummary> search(
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "pipeline", required = false) String pipeline,
            @RequestParam(name = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(name = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        return searchExecutions.search(
                new ExecutionSearchCriteria(status, pipeline, from, to, page, size));
    }

    @GetMapping("/statistics")
    public ExecutionStatistics statistics(
            @RequestParam(name = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(name = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return executionStatistics.statistics(from, to);
    }

    @GetMapping("/{id}")
    public ExecutionQueryService.ExecutionStatus detail(@PathVariable("id") UUID id) {
        return queryService.findStatus(id).orElseThrow(ExecutionController::notFound);
    }

    @GetMapping("/{id}/steps")
    public ExecutionQueryService.ExecutionSteps steps(@PathVariable("id") UUID id) {
        return queryService.findSteps(id).orElseThrow(ExecutionController::notFound);
    }

    /** Retained records of the execution: {@code kind=accepted} or {@code kind=rejected}. */
    @GetMapping("/{id}/records")
    public Object records(
            @PathVariable("id") UUID id,
            @RequestParam(name = "kind") String kind) {
        return switch (kind) {
            case "accepted" -> queryService.findCashRecords(id).orElseThrow(ExecutionController::notFound);
            case "rejected" -> queryService.findRejectedRecords(id).orElseThrow(ExecutionController::notFound);
            default -> throw new IllegalArgumentException("kind must be 'accepted' or 'rejected'");
        };
    }

    /** @deprecated use {@code GET /api/executions/{id}/records?kind=accepted}. */
    @Deprecated
    @GetMapping("/{id}/cash-records")
    public ExecutionQueryService.ExecutionCashRecords cashRecords(@PathVariable("id") UUID id) {
        return queryService.findCashRecords(id).orElseThrow(ExecutionController::notFound);
    }

    /** @deprecated use {@code GET /api/executions/{id}/records?kind=rejected}. */
    @Deprecated
    @GetMapping("/{id}/rejected-records")
    public ExecutionQueryService.ExecutionRejectedRecords rejectedRecords(@PathVariable("id") UUID id) {
        return queryService.findRejectedRecords(id).orElseThrow(ExecutionController::notFound);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Execution request not found");
    }
}
