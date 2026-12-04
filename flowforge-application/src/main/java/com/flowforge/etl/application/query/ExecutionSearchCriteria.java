package com.flowforge.etl.application.query;

import java.time.Instant;
import java.util.Set;

/**
 * Filters for the execution history, newest request first. Every filter is optional;
 * {@code from} is inclusive and {@code to} exclusive, both on the request time.
 */
public record ExecutionSearchCriteria(
        String status,
        String pipelineType,
        Instant from,
        Instant to,
        int page,
        int size) {

    public static final int MAX_PAGE_SIZE = 100;

    /** Statuses as the API reports them: request states, then execution states. */
    public static final Set<String> STATUSES = Set.of(
            "QUEUED", "DISPATCHED", "RUNNING", "SUCCEEDED", "PARTIAL_SUCCESS", "FAILED");

    public ExecutionSearchCriteria {
        status = blankToNull(status);
        pipelineType = blankToNull(pipelineType);
        if (status != null && !STATUSES.contains(status)) {
            throw new IllegalArgumentException("Unknown status: " + status
                    + ". Use one of " + STATUSES.stream().sorted().toList());
        }
        if (from != null && to != null && !from.isBefore(to)) {
            throw new IllegalArgumentException("'from' must be before 'to'");
        }
        if (page < 0) {
            throw new IllegalArgumentException("Page must not be negative");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Size must be between 1 and " + MAX_PAGE_SIZE);
        }
    }

    public long offset() {
        return (long) page * size;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
