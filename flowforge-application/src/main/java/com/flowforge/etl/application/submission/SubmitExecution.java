package com.flowforge.etl.application.submission;

import com.flowforge.etl.application.outbox.PipelineExecutionRequestOutbox;
import com.flowforge.etl.application.pipeline.PipelineDescriptor;
import com.flowforge.etl.application.request.PipelineExecutionRequest;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Use case: accept an execution request and store it in the outbox in one transaction.
 * A worker dispatches and runs it later; nothing is executed in the caller's thread.
 *
 * <p>Only registered pipeline types are accepted, and their required parameters must be
 * present. The worker validates the parameter values again before running.</p>
 */
public final class SubmitExecution {

    private final PipelineExecutionRequestOutbox outbox;
    private final List<PipelineDescriptor> pipelines;
    private final Clock clock;

    public SubmitExecution(
            PipelineExecutionRequestOutbox outbox, List<PipelineDescriptor> pipelines, Clock clock) {
        this.outbox = Objects.requireNonNull(outbox, "Outbox must not be null");
        this.pipelines = List.copyOf(pipelines);
        this.clock = Objects.requireNonNull(clock, "Clock must not be null");
    }

    public PipelineExecutionRequest submit(String pipelineType, Map<String, String> parameters) {
        PipelineDescriptor pipeline = find(pipelineType).orElseThrow(() ->
                new IllegalArgumentException("Unsupported pipeline type. Supported types: "
                        + pipelines.stream().map(PipelineDescriptor::type).sorted().toList()));
        if (parameters == null) {
            throw new IllegalArgumentException("Parameters must not be null");
        }
        parameters.forEach((key, value) -> {
            if (key == null || key.isBlank() || value == null) {
                throw new IllegalArgumentException(
                        "Parameter keys must be non-blank and values must not be null");
            }
        });
        for (PipelineDescriptor.Parameter parameter : pipeline.parameters()) {
            String value = parameters.get(parameter.name());
            if (parameter.required() && (value == null || value.isBlank())) {
                throw new IllegalArgumentException(
                        "Missing required " + pipeline.type() + " parameter: " + parameter.name());
            }
        }

        PipelineExecutionRequest request = new PipelineExecutionRequest(
                UUID.randomUUID(), pipeline.type(), parameters, clock.instant());
        outbox.enqueue(request);
        return request;
    }

    private Optional<PipelineDescriptor> find(String pipelineType) {
        return pipelines.stream().filter(pipeline -> pipeline.type().equals(pipelineType)).findFirst();
    }
}
