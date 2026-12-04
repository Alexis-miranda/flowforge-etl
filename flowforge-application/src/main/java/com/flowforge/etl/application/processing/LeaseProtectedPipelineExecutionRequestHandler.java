package com.flowforge.etl.application.processing;

import com.flowforge.etl.core.domain.PipelineDefinition;
import com.flowforge.etl.core.domain.PipelineStatus;
import com.flowforge.etl.core.domain.PipelineStep;
import com.flowforge.etl.core.execution.DuplicatePipelineExecutionException;
import com.flowforge.etl.core.execution.FailureClassification;
import com.flowforge.etl.core.execution.PersistedStepExecution;
import com.flowforge.etl.core.execution.PersistedStepExecutionStatus;
import com.flowforge.etl.core.execution.StepExecutionRecord;
import com.flowforge.etl.core.execution.StepExecutionStatus;
import com.flowforge.etl.core.execution.PipelineExecutionLease;
import com.flowforge.etl.core.execution.PipelineExecutionSnapshot;
import com.flowforge.etl.core.repository.PipelineExecutionLeaseRepository;
import com.flowforge.etl.core.repository.PipelineExecutionRepository;
import com.flowforge.etl.application.request.PipelineExecutionRequest;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ScheduledExecutorService;

/**
 * Executes resolved requests under a SQL-backed execution lease.
 *
 * <p>The execution repository supplied here must be the same durable repository
 * used by each resolved PipelineExecutor. The repository's atomic execution-ID
 * claim is the final duplicate-execution guard.</p>
 *
 * <p>The handler periodically renews the lease while the pipeline runs. If a
 * renewal fails, execution is stopped at the next guard check. Long-running
 * step implementations should call the context guard before irreversible
 * side effects; fencing-token validation remains mandatory at persistence and
 * external side-effect boundaries.</p>
 *
 * <p>Existing terminal executions are treated as duplicate deliveries and are
 * not executed again. An existing RUNNING execution found while this handler
 * holds a freshly acquired lease was abandoned by a worker whose lease expired
 * (crash, kill or network partition). It is closed as FAILED with an explicit
 * reason that names the interrupted step and the steps that had completed, and
 * the request is then acknowledged. The execution is not resumed: the
 * interrupted step may have written partial data, so an operator must
 * reconcile before submitting a new execution. A late write from the old
 * worker cannot reopen it, because repositories only update RUNNING rows.</p>
 */
public final class LeaseProtectedPipelineExecutionRequestHandler
        implements PipelineExecutionRequestHandler {

    private final PipelineExecutionRequestPipelineResolver resolver;
    private final PipelineExecutionLeaseRepository leaseRepository;
    private final PipelineExecutionRepository executionRepository;
    private final String ownerId;
    private final Duration leaseDuration;
    private final Duration renewalInterval;
    private final ScheduledExecutorService renewalScheduler;

    public LeaseProtectedPipelineExecutionRequestHandler(
            PipelineExecutionRequestPipelineResolver resolver,
            PipelineExecutionLeaseRepository leaseRepository,
            PipelineExecutionRepository executionRepository,
            String ownerId,
            Duration leaseDuration,
            Duration renewalInterval,
            ScheduledExecutorService renewalScheduler) {
        this.resolver = Objects.requireNonNull(resolver, "Pipeline resolver must not be null");
        this.leaseRepository = Objects.requireNonNull(leaseRepository, "Lease repository must not be null");
        this.executionRepository = Objects.requireNonNull(executionRepository, "Execution repository must not be null");
        if (ownerId == null || ownerId.isBlank()) {
            throw new IllegalArgumentException("Worker owner ID must not be blank");
        }
        if (leaseDuration == null || leaseDuration.isZero() || leaseDuration.isNegative()) {
            throw new IllegalArgumentException("Lease duration must be positive");
        }
        this.ownerId = ownerId;
        if (renewalInterval == null || renewalInterval.isZero()
                || renewalInterval.isNegative()
                || renewalInterval.compareTo(leaseDuration) >= 0) {
            throw new IllegalArgumentException(
                    "Renewal interval must be positive and shorter than the lease duration");
        }
        this.leaseDuration = leaseDuration;
        this.renewalInterval = renewalInterval;
        this.renewalScheduler = Objects.requireNonNull(
                renewalScheduler, "Lease renewal scheduler must not be null");
    }

    @Override
    public void handle(PipelineExecutionRequest request) {
        Objects.requireNonNull(request, "Request must not be null");
        PipelineExecutionRequestPipeline resolved = resolver.resolve(request);
        if (resolved == null) {
            throw new NonRetryablePipelineExecutionRequestException(
                    "No pipeline is registered for type: " + request.pipelineType());
        }

        String executionId = request.executionId().toString();
        Optional<PipelineExecutionLease> acquired = leaseRepository.tryAcquire(
                executionId, ownerId, leaseDuration);
        if (acquired.isEmpty()) {
            throw new ExecutionLeaseUnavailableException(executionId);
        }

        PipelineExecutionLease lease = acquired.orElseThrow();
        RuntimeException processingFailure = null;
        try {
            try (RenewingPipelineExecutionLeaseGuard leaseGuard =
                         new RenewingPipelineExecutionLeaseGuard(
                                 leaseRepository, lease, leaseDuration,
                                 renewalInterval, renewalScheduler)) {
                Optional<PipelineExecutionSnapshot> existing =
                        executionRepository.findSnapshotByExecutionId(executionId);
                if (existing.isPresent()) {
                    handleExistingExecution(existing.orElseThrow(), resolved, executionId);
                    return;
                }

                try {
                    resolved.executor().executeWithLease(
                            resolved.definition(), lease, leaseGuard);
                } catch (DuplicatePipelineExecutionException duplicate) {
                    PipelineExecutionSnapshot snapshot = executionRepository
                            .findSnapshotByExecutionId(executionId)
                            .orElseThrow(() -> duplicate);
                    handleExistingExecution(snapshot, resolved, executionId);
                }
            }
        } catch (RuntimeException failure) {
            processingFailure = failure;
            throw failure;
        } finally {
            try {
                if (!leaseRepository.release(lease)) {
                    IllegalStateException lostLease = new IllegalStateException(
                            "Execution lease was lost before request handling completed: "
                                    + executionId);
                    if (processingFailure != null) {
                        processingFailure.addSuppressed(lostLease);
                    } else {
                        throw lostLease;
                    }
                }
            } catch (RuntimeException releaseFailure) {
                if (processingFailure != null) {
                    processingFailure.addSuppressed(releaseFailure);
                } else {
                    throw releaseFailure;
                }
            }
        }
    }

    private void handleExistingExecution(
            PipelineExecutionSnapshot snapshot,
            PipelineExecutionRequestPipeline resolved,
            String executionId) {
        if (!snapshot.pipelineId().equals(resolved.definition().id())) {
            throw new NonRetryablePipelineExecutionRequestException(
                    "Execution ID is already registered for a different pipeline: "
                            + executionId);
        }
        if (snapshot.status() == PipelineStatus.RUNNING) {
            closeInterruptedExecution(snapshot, resolved.definition());
        }
    }

    private void closeInterruptedExecution(
            PipelineExecutionSnapshot snapshot, PipelineDefinition definition) {
        String executionId = snapshot.executionId();
        List<PersistedStepExecution> steps = executionRepository.findStepExecutions(executionId);
        Optional<PersistedStepExecution> interruptedStep = steps.stream()
                .filter(step -> step.status() == PersistedStepExecutionStatus.RUNNING)
                .findFirst();
        List<String> completedSteps = steps.stream()
                .filter(step -> step.status() == PersistedStepExecutionStatus.SUCCEEDED)
                .map(PersistedStepExecution::stepId)
                .toList();

        String reason = interruptionReason(interruptedStep, completedSteps);
        Instant now = Instant.now();

        interruptedStep.ifPresent(step -> executionRepository.finishStep(
                executionId,
                new StepExecutionRecord(
                        step.stepId(),
                        stepName(definition, step.stepId()),
                        StepExecutionStatus.FAILED,
                        step.startedAt(),
                        latest(now, step.startedAt()),
                        null,
                        reason,
                        null,
                        null,
                        null,
                        FailureClassification.REQUIRES_HUMAN_INTERVENTION)));

        executionRepository.update(new PipelineExecutionSnapshot(
                executionId,
                snapshot.pipelineId(),
                PipelineStatus.FAILED,
                interruptedStep.map(PersistedStepExecution::stepId).orElse(null),
                reason,
                snapshot.startedAt(),
                latest(now, snapshot.startedAt()),
                snapshot.totalRecords(),
                snapshot.validRecords(),
                snapshot.rejectedRecords()));
    }

    static String interruptionReason(
            Optional<PersistedStepExecution> interruptedStep, List<String> completedSteps) {
        String where = interruptedStep
                .map(step -> "during step '" + step.stepId() + "'")
                .orElse("before any step started");
        String completed = completedSteps.isEmpty()
                ? "none"
                : String.join(", ", completedSteps);
        return "Execution interrupted: the worker running it stopped " + where
                + " and its lease expired. Completed steps: " + completed + ". "
                + "Data written by the interrupted step may be partial; "
                + "reconcile it before submitting a new execution.";
    }

    private static String stepName(PipelineDefinition definition, String stepId) {
        return definition.steps().stream()
                .filter(step -> step.id().equals(stepId))
                .map(PipelineStep::name)
                .findFirst()
                .orElse(stepId);
    }

    // Protects the finish >= start invariant when worker clocks disagree.
    private static Instant latest(Instant now, Instant startedAt) {
        return now.isBefore(startedAt) ? startedAt : now;
    }
}
