package com.flowforge.etl.core.execution;

import com.flowforge.etl.core.domain.PipelineStatus;
import com.flowforge.etl.core.domain.PipelineStep;
import com.flowforge.etl.core.repository.PipelineExecutionRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Handles persistence of execution snapshots and completed execution results.
 */
final class PipelineExecutionPersistence {

    private final PipelineExecutionRepository repository;

    PipelineExecutionPersistence(PipelineExecutionRepository repository) {
        this.repository = repository;
    }

    /**
     * Records the initial running snapshot before any pipeline step executes.
     */
    void persistStart(PipelineExecution execution) {
        if (repository == null) {
            return;
        }

        boolean claimed;
        try {
            claimed = repository.tryStart(toSnapshot(
                    execution.executionId(),
                    execution.pipelineId(),
                    execution.status(),
                    null,
                    null,
                    execution.startedAt(),
                    execution.finishedAt(),
                    0, 0, 0));
        } catch (RuntimeException exception) {
            throw new PipelineExecutionPersistenceException(
                    execution.executionId(),
                    execution.pipelineId(),
                    List.of(new PipelineExecutionPersistenceException.Failure(
                            PipelineExecutionPersistenceException.Operation.START,
                            exception)),
                    null);
        }

        if (!claimed) {
            throw new DuplicatePipelineExecutionException(
                    execution.executionId());
        }
    }

    void persistStepStart(String executionId, PipelineStep step, Instant startedAt) {
        if (repository == null) return;
        try {
            repository.startStep(executionId, step.id(), step.name(), startedAt);
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Could not persist start of step '"
                    + step.id() + "' for execution " + executionId, exception);
        }
    }

    void persistStepFinish(String executionId, StepExecutionRecord record) {
        if (repository == null) return;
        try {
            repository.finishStep(executionId, record);
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Could not persist final state of step '"
                    + record.stepId() + "' for execution " + executionId, exception);
        }
    }
    /**
     * Updates the final snapshot and saves the result independently.
     *
     * <p>Both operations are attempted even if the snapshot update fails.</p>
     */
    PipelineExecutionResult persistResult(PipelineExecutionResult result) {
        if (repository == null) {
            return result;
        }

        List<PipelineExecutionPersistenceException.Failure> failures =
                new ArrayList<>();
        try {
            repository.update(toSnapshot(
                    result.executionId(),
                    result.pipelineId(),
                    result.status(),
                    result.failedStepId(),
                    result.errorMessage(),
                    result.startedAt(),
                    result.finishedAt(),
                    result.totalRecords(), result.validRecords(), result.rejectedRecords()));
        } catch (RuntimeException exception) {
            failures.add(new PipelineExecutionPersistenceException.Failure(
                    PipelineExecutionPersistenceException.Operation.UPDATE,
                    exception));
        }

        try {
            repository.save(result);
        } catch (RuntimeException exception) {
            failures.add(new PipelineExecutionPersistenceException.Failure(
                    PipelineExecutionPersistenceException.Operation.SAVE,
                    exception));
        }

        if (!failures.isEmpty()) {
            throw new PipelineExecutionPersistenceException(
                    result.executionId(),
                    result.pipelineId(),
                    failures,
                    result);
        }
        return result;
    }

    private PipelineExecutionSnapshot toSnapshot(
            String executionId,
            String pipelineId,
            PipelineStatus status,
            String failedStepId,
            String errorMessage,
            Instant startedAt,
            Instant finishedAt,
            int totalRecords,
            int validRecords,
            int rejectedRecords) {
        return new PipelineExecutionSnapshot(
                executionId,
                pipelineId,
                status,
                failedStepId,
                errorMessage,
                startedAt,
                finishedAt,
                totalRecords, validRecords, rejectedRecords);
    }
}
