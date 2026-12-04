package com.flowforge.etl.core.execution;

import com.flowforge.etl.core.domain.PipelineDefinition;
import com.flowforge.etl.core.domain.PipelineStatus;
import com.flowforge.etl.core.domain.PipelineStep;
import com.flowforge.etl.core.outcome.OutcomeDecision;
import com.flowforge.etl.core.outcome.OutcomePolicy;
import com.flowforge.etl.core.outcome.RecordCounts;
import com.flowforge.etl.core.repository.PipelineExecutionRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Executes the steps defined in a pipeline. */
public class PipelineExecutor {
    private static final Logger LOGGER = Logger.getLogger(PipelineExecutor.class.getName());
    private final StepExecutorRegistry executorRegistry;
    private final PipelineExecutionListener listener;
    private final PipelineExecutionPersistence persistence;

    public PipelineExecutor(List<StepExecutor> stepExecutors) { this(stepExecutors, null, null); }
    public PipelineExecutor(List<StepExecutor> stepExecutors, PipelineExecutionListener listener) {
        this(stepExecutors, listener, null);
    }
    public PipelineExecutor(List<StepExecutor> stepExecutors, PipelineExecutionListener listener,
                            PipelineExecutionRepository repository) {
        this.executorRegistry = new StepExecutorRegistry(stepExecutors);
        this.listener = listener;
        this.persistence = new PipelineExecutionPersistence(repository);
    }

    /** Executes all steps using a generated execution ID. */
    public PipelineExecutionResult execute(PipelineDefinition pipeline) {
        validatePipeline(pipeline);
        return execute(pipeline, new PipelineExecution(pipeline.id()));
    }

    /** Executes all steps using the supplied execution ID. */
    public PipelineExecutionResult execute(PipelineDefinition pipeline, String executionId) {
        validatePipeline(pipeline);
        return execute(pipeline, new PipelineExecution(pipeline.id(), executionId));
    }

    /**
     * Executes a pipeline under the supplied lease. This method does not
     * acquire, renew, or release the lease.
     */
    public PipelineExecutionResult executeWithLease(PipelineDefinition pipeline,
                                                     PipelineExecutionLease lease) {
        validatePipeline(pipeline);
        if (lease == null) throw new IllegalArgumentException("Execution lease must not be null");
        PipelineExecution execution = new PipelineExecution(pipeline.id(), lease.executionId());
        return execute(pipeline, execution, lease);
    }

    private PipelineExecutionResult execute(PipelineDefinition pipeline, PipelineExecution execution) {
        return execute(pipeline, execution, null);
    }

    private PipelineExecutionResult execute(PipelineDefinition pipeline, PipelineExecution execution,
                                            PipelineExecutionLease lease) {
        return execute(pipeline, execution, lease, null);
    }

    /**
     * Executes under a lease while checking its current ownership between steps.
     * Long-running step implementations should also call
     * {@link PipelineExecutionContext#assertLeaseValid()} before irreversible work.
     */
    public PipelineExecutionResult executeWithLease(
            PipelineDefinition pipeline,
            PipelineExecutionLease lease,
            PipelineExecutionLeaseGuard leaseGuard) {
        validatePipeline(pipeline);
        if (lease == null) throw new IllegalArgumentException("Execution lease must not be null");
        if (leaseGuard == null) throw new IllegalArgumentException("Lease guard must not be null");
        PipelineExecution execution = new PipelineExecution(pipeline.id(), lease.executionId());
        return execute(pipeline, execution, lease, leaseGuard);
    }

    private PipelineExecutionResult execute(PipelineDefinition pipeline, PipelineExecution execution,
            PipelineExecutionLease lease, PipelineExecutionLeaseGuard leaseGuard) {
        PipelineExecutionContext context =
                new PipelineExecutionContext(execution.executionId(), lease, leaseGuard);
        StepExecutionHistory history = new StepExecutionHistory();
        context.assertLeaseValid();
        persistence.persistStart(execution);
        notifyStatus(pipeline.id(), execution.status());

        List<PipelineStep> steps = pipeline.steps();
        for (int index = 0; index < steps.size(); index++) {
            PipelineStep step = steps.get(index);
            context.assertLeaseValid();
            Instant stepStartedAt = Instant.now();
            persistence.persistStepStart(execution.executionId(), step, stepStartedAt);
            context.assertLeaseValid();
            StepExecutor stepExecutor;
            try {
                stepExecutor = executorRegistry.resolve(step);
            } catch (IllegalStateException exception) {
                return failExecution(execution, pipeline, step, index,
                        steps, history, exception, stepStartedAt, context);
            }
            try {
                stepExecutor.execute(step, context);
            } catch (PipelineExecutionLeaseLostException lostLease) {
                throw lostLease;
            } catch (RuntimeException exception) {
                return failExecution(execution, pipeline, step, index,
                        steps, history, exception, stepStartedAt, context);
            }
            context.assertLeaseValid();
            history.recordSucceeded(step, stepStartedAt);
            persistence.persistStepFinish(execution.executionId(),
                    history.records().get(history.records().size() - 1));

            Optional<OutcomeDecision.Failed> earlyFailure =
                    pipeline.outcomePolicy().afterStep(step.id(), context);
            if (earlyFailure.isPresent()) {
                return failByOutcome(execution, pipeline, steps, index, earlyFailure.get(),
                        history, context);
            }
        }
        context.assertLeaseValid();
        OutcomeDecision decision = pipeline.outcomePolicy().afterAllSteps(context);
        switch (decision) {
            case OutcomeDecision.Failed failed -> {
                return failByOutcome(execution, pipeline, steps, steps.size() - 1, failed,
                        history, context);
            }
            case OutcomeDecision.PartiallySucceeded partial -> execution.completePartiallySuccessfully();
            case OutcomeDecision.Succeeded succeeded -> execution.completeSuccessfully();
        }
        notifyStatus(pipeline.id(), execution.status());
        return persistence.persistResult(toResult(execution, null, null, history, pipeline, context));
    }

    /**
     * Fails an execution whose steps all succeeded so far, as decided by its outcome policy.
     * Steps after {@code lastExecutedIndex} are recorded as skipped. The failure is attributed
     * to the step the policy names when that step succeeded in this run; otherwise to the last
     * executed step, so the persisted history always identifies a real step.
     */
    private PipelineExecutionResult failByOutcome(PipelineExecution execution, PipelineDefinition pipeline,
            List<PipelineStep> steps, int lastExecutedIndex, OutcomeDecision.Failed failed,
            StepExecutionHistory history, PipelineExecutionContext context) {
        if (lastExecutedIndex < 0) {
            throw new IllegalStateException("Outcome policy of pipeline " + pipeline.id()
                    + " failed an execution that ran no steps");
        }
        PipelineStep attributedStep = steps.subList(0, lastExecutedIndex + 1).stream()
                .filter(candidate -> candidate.id().equals(failed.attributedStepId()))
                .findFirst()
                .orElse(steps.get(lastExecutedIndex));
        history.recordSkippedAfterFailure(steps, lastExecutedIndex, attributedStep);
        List<StepExecutionRecord> records = history.records();
        for (int skippedIndex = lastExecutedIndex + 1; skippedIndex < records.size(); skippedIndex++) {
            persistence.persistStepFinish(execution.executionId(), records.get(skippedIndex));
        }
        execution.fail();
        notifyStatus(pipeline.id(), execution.status());
        return persistence.persistResult(toResult(
                execution, attributedStep.id(), failed.message(), history, pipeline, context));
    }

    private void validatePipeline(PipelineDefinition pipeline) {
        if (pipeline == null) throw new IllegalArgumentException("Pipeline must not be null");
    }

    private PipelineExecutionResult failExecution(PipelineExecution execution, PipelineDefinition pipeline,
            PipelineStep failedStep, int failedIndex, List<PipelineStep> steps,
            StepExecutionHistory history, RuntimeException exception, Instant stepStartedAt,
            PipelineExecutionContext context) {
        String errorMessage = history.recordFailed(failedStep, exception, stepStartedAt);
        history.recordSkippedAfterFailure(steps, failedIndex, failedStep);
        List<StepExecutionRecord> records = history.records();
        for (int index = failedIndex; index < records.size(); index++) {
            persistence.persistStepFinish(execution.executionId(), records.get(index));
        }
        execution.fail();
        notifyStatus(pipeline.id(), execution.status());
        return persistence.persistResult(toResult(
                execution, failedStep.id(), errorMessage, history, pipeline, context));
    }

    private PipelineExecutionResult toResult(PipelineExecution execution, String failedStepId,
            String errorMessage, StepExecutionHistory history, PipelineDefinition pipeline,
            PipelineExecutionContext context) {
        RecordCounts counts = pipeline.outcomePolicy().recordCounts(context);
        return new PipelineExecutionResult(execution.executionId(), execution.pipelineId(),
                execution.status(), failedStepId, errorMessage, execution.startedAt(),
                execution.finishedAt(), history.records(), counts.total(), counts.valid(), counts.rejected());
    }

    /** Notifies the listener without interrupting execution if it fails. */
    private void notifyStatus(String pipelineId, PipelineStatus status) {
        if (listener == null) return;
        try {
            listener.onStatusChanged(pipelineId, status);
        } catch (RuntimeException exception) {
            LOGGER.log(Level.WARNING, "Pipeline status listener failed for pipeline " + pipelineId
                    + " while notifying status " + status, exception);
        }
    }
}