package com.flowforge.etl.application.query;

import java.util.Objects;

/** Use case: list execution history with filters and pagination. */
public final class SearchExecutions {

    private final ExecutionQueryRepository repository;

    public SearchExecutions(ExecutionQueryRepository repository) {
        this.repository = Objects.requireNonNull(repository, "Query repository must not be null");
    }

    public Page<ExecutionSummary> search(ExecutionSearchCriteria criteria) {
        return repository.search(Objects.requireNonNull(criteria, "Criteria must not be null"));
    }
}
