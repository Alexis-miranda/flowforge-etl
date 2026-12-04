package com.flowforge.etl.application.query;

import java.time.Instant;

/**
 * One accepted execution request and, once a worker started it, its execution state.
 *
 * <p>{@code status} is QUEUED or DISPATCHED while the request waits in the outbox or the
 * queue, and the execution status afterwards. {@code pipelineId} and the timing fields are
 * null until a worker starts the execution.</p>
 */
public record ExecutionSummary(
        String executionId,
        String pipelineType,
        String pipelineId,
        String status,
        String failedStepId,
        String errorMessage,
        Instant requestedAt,
        Instant startedAt,
        Instant finishedAt,
        String sourceFile,
        int totalRecords,
        int validRecords,
        int rejectedRecords) {
}
