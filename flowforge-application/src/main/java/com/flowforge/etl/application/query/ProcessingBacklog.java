package com.flowforge.etl.application.query;

import java.time.Instant;

/**
 * Work not finished yet: requests still in the outbox and executions still running.
 * A growing backlog with an old {@code oldestPendingRequestAt} means no worker is
 * dispatching or the broker is unreachable.
 */
public record ProcessingBacklog(
        long pendingRequests,
        Instant oldestPendingRequestAt,
        long runningExecutions) {
}
