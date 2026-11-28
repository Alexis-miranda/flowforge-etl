package com.flowforge.etl.core.execution;

import com.flowforge.etl.core.domain.PipelineStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Represents a single execution of a pipeline.
 */
public class PipelineExecution {

    private final String executionId;
    private final String pipelineId;
    private final Instant startedAt;

    private PipelineStatus status;
    private Instant finishedAt;

    /**
     * Creates a new pipeline execution with a generated identifier.
     *
     * @param pipelineId the identifier of the pipeline
     * @throws IllegalArgumentException if the pipeline ID is null or blank
     */
    public PipelineExecution(String pipelineId) {
        this(pipelineId, UUID.randomUUID().toString());
    }

    /**
     * Creates a new pipeline execution with a supplied identifier.
     *
     * @param pipelineId the identifier of the pipeline
     * @param executionId the identifier assigned to this execution
     * @throws IllegalArgumentException if either identifier is null or blank
     */
    public PipelineExecution(String pipelineId, String executionId) {
        if (pipelineId == null || pipelineId.isBlank()) {
            throw new IllegalArgumentException(
                    "Pipeline ID must not be null or blank");
        }
        if (executionId == null || executionId.isBlank()) {
            throw new IllegalArgumentException(
                    "Execution ID must not be null or blank");
        }

        this.executionId = executionId;
        this.pipelineId = pipelineId;
        this.status = PipelineStatus.RUNNING;
        this.startedAt = Instant.now();
    }

    /**
     * Marks the execution as successfully completed.
     *
     * @throws IllegalStateException if the execution is already finished
     */
    public void completeSuccessfully() {
        finish(PipelineStatus.SUCCEEDED);
    }

    /** Marks an execution completed after processing valid rows and rejecting invalid rows. */
    public void completePartiallySuccessfully() {
        finish(PipelineStatus.PARTIAL_SUCCESS);
    }

    /**
     * Marks the execution as failed.
     *
     * @throws IllegalStateException if the execution is already finished
     */
    public void fail() {
        finish(PipelineStatus.FAILED);
    }

    private void finish(PipelineStatus finalStatus) {
        if (status != PipelineStatus.RUNNING) {
            throw new IllegalStateException(
                    "Pipeline execution has already finished");
        }

        this.status = finalStatus;
        this.finishedAt = Instant.now();
    }

    public String executionId() {
        return executionId;
    }

    public String pipelineId() {
        return pipelineId;
    }

    public PipelineStatus status() {
        return status;
    }

    public Instant startedAt() {
        return startedAt;
    }

    public Instant finishedAt() {
        return finishedAt;
    }

    /**
     * Creates a result describing the current execution outcome.
     *
     * @param failedStepId the identifier of the failed step, if any
     * @param errorMessage the error message, if any
     * @return the execution result
     * @throws IllegalStateException if the execution has not finished
     */
    public PipelineExecutionResult toResult(
            String failedStepId,
            String errorMessage) {

        if (status == PipelineStatus.RUNNING) {
            throw new IllegalStateException(
                    "Cannot create a result for an unfinished execution");
        }

        return new PipelineExecutionResult(
                executionId,
                pipelineId,
                status,
                failedStepId,
                errorMessage,
                startedAt,
                finishedAt
        );
    }
}
