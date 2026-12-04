package com.flowforge.etl.application.query;

import java.time.Instant;
import java.util.Objects;

/** Use case: totals by status and pipeline, and the rejection rate, over a time window. */
public final class GetExecutionStatistics {

    private final ExecutionQueryRepository repository;

    public GetExecutionStatistics(ExecutionQueryRepository repository) {
        this.repository = Objects.requireNonNull(repository, "Query repository must not be null");
    }

    public ExecutionStatistics statistics(Instant from, Instant to) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw new IllegalArgumentException("'from' must be before 'to'");
        }
        return repository.statistics(from, to);
    }
}
