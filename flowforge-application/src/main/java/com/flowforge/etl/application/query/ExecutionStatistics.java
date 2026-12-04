package com.flowforge.etl.application.query;

import java.time.Instant;
import java.util.Map;

/**
 * Totals over the requests made in {@code [from, to)}; a null bound is open.
 *
 * @param rejectionRate rejected records divided by processed records, or 0 when none
 */
public record ExecutionStatistics(
        Instant from,
        Instant to,
        long executions,
        Map<String, Long> byStatus,
        Map<String, Long> byPipeline,
        long totalRecords,
        long validRecords,
        long rejectedRecords,
        double rejectionRate) {

    public ExecutionStatistics {
        byStatus = Map.copyOf(byStatus);
        byPipeline = Map.copyOf(byPipeline);
    }
}
