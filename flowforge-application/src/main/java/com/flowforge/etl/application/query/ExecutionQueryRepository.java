package com.flowforge.etl.application.query;

import java.time.Instant;

/** Read model over execution requests and executions, for the history and the dashboard. */
public interface ExecutionQueryRepository {

    Page<ExecutionSummary> search(ExecutionSearchCriteria criteria);

    ExecutionStatistics statistics(Instant from, Instant to);

    ProcessingBacklog backlog();
}
