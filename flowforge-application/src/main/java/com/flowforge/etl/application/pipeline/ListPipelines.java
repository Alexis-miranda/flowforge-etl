package com.flowforge.etl.application.pipeline;

import com.flowforge.etl.application.query.ExecutionQueryRepository;
import com.flowforge.etl.application.query.ExecutionSearchCriteria;
import com.flowforge.etl.application.query.ExecutionSummary;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Use case: the pipelines this installation can run, each with its latest execution. */
public final class ListPipelines {

    private final List<PipelineDescriptor> pipelines;
    private final ExecutionQueryRepository executions;

    public ListPipelines(List<PipelineDescriptor> pipelines, ExecutionQueryRepository executions) {
        this.pipelines = List.copyOf(pipelines);
        this.executions = Objects.requireNonNull(executions, "Query repository must not be null");
        long distinctTypes = this.pipelines.stream().map(PipelineDescriptor::type).distinct().count();
        if (distinctTypes != this.pipelines.size()) {
            throw new IllegalArgumentException("Pipeline types must be unique");
        }
    }

    public List<PipelineOverview> list() {
        return pipelines.stream().map(this::overview).toList();
    }

    public Optional<PipelineOverview> find(String type) {
        return pipelines.stream()
                .filter(pipeline -> pipeline.type().equals(type))
                .findFirst()
                .map(this::overview);
    }

    private PipelineOverview overview(PipelineDescriptor pipeline) {
        Optional<ExecutionSummary> latest = executions.search(
                new ExecutionSearchCriteria(null, pipeline.type(), null, null, 0, 1))
                .items().stream().findFirst();
        return new PipelineOverview(pipeline, latest.orElse(null));
    }

    public record PipelineOverview(PipelineDescriptor pipeline, ExecutionSummary latestExecution) {
    }
}
