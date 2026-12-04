package com.flowforge.etl.infra.postgres;

import com.flowforge.etl.core.domain.PipelineStatus;
import com.flowforge.etl.core.execution.PipelineExecutionResult;
import com.flowforge.etl.core.execution.PipelineExecutionSnapshot;
import com.flowforge.etl.core.execution.PersistedStepExecutionStatus;
import com.flowforge.etl.core.execution.StepExecutionRecord;
import com.flowforge.etl.core.execution.StepExecutionStatus;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PostgresPipelineExecutionRepositoryIntegrationTest {

    @Test
    void shouldPersistAndUpdatePipelineExecutionAudit() {
        Assumptions.assumeTrue(
                PostgresTestDatabase.isAvailable(),
                "SQL Server integration test requires database environment variables");

        PostgresPipelineExecutionRepository repository =
                new PostgresPipelineExecutionRepository(PostgresTestDatabase.dataSource());

        String executionId = UUID.randomUUID().toString();
        String pipelineId = "audit-integration-" + executionId;

        Instant startedAt = Instant.now()
                .truncatedTo(ChronoUnit.MICROS);

        PipelineExecutionSnapshot running =
                new PipelineExecutionSnapshot(
                        executionId,
                        pipelineId,
                        PipelineStatus.RUNNING,
                        null,
                        null,
                        startedAt,
                        null);

        // Insert the initial RUNNING record.
        repository.start(running);

        // A repeated claim must be reported as a duplicate, not a SQL failure.
        assertFalse(repository.tryStart(running));

        List<PipelineExecutionSnapshot> runningHistory =
                repository.findSnapshotsByPipelineId(pipelineId);

        assertEquals(1, runningHistory.size());
        assertEquals(PipelineStatus.RUNNING, runningHistory.get(0).status());
        PipelineExecutionSnapshot persistedRunning =
                repository.findSnapshotByExecutionId(executionId)
                        .orElseThrow(() ->
                                new AssertionError(
                                        "RUNNING audit record was not found"));

        assertEquals(executionId, persistedRunning.executionId());
        assertEquals(pipelineId, persistedRunning.pipelineId());
        assertEquals(PipelineStatus.RUNNING, persistedRunning.status());
        assertEquals(startedAt, persistedRunning.startedAt());
        assertEquals(null, persistedRunning.finishedAt());


        Instant stepStartedAt = startedAt.plusSeconds(1);
        Instant stepFinishedAt = stepStartedAt.plusSeconds(2);
        repository.startStep(executionId, "step-1", "Integration step", stepStartedAt);
        assertEquals(PersistedStepExecutionStatus.RUNNING,
                repository.findStepExecutions(executionId).get(0).status());
        repository.finishStep(executionId, new StepExecutionRecord(
                "step-1", "Integration step", StepExecutionStatus.SUCCEEDED,
                stepStartedAt, stepFinishedAt,
                null, null, null, null, null));
        assertEquals(List.of(PersistedStepExecutionStatus.SUCCEEDED),
                repository.findStepExecutions(executionId).stream()
                        .map(step -> step.status()).toList());

        Instant finishedAt = Instant.now()
                .truncatedTo(ChronoUnit.MICROS);

        PipelineExecutionSnapshot succeeded =
                new PipelineExecutionSnapshot(
                        executionId,
                        pipelineId,
                        PipelineStatus.SUCCEEDED,
                        null,
                        null,
                        startedAt,
                        finishedAt);

        // Update the same row to its final status.
        repository.update(succeeded);

        PipelineExecutionResult result =
                new PipelineExecutionResult(
                        executionId,
                        pipelineId,
                        PipelineStatus.SUCCEEDED,
                        null,
                        null,
                        startedAt,
                        finishedAt);

        // Verify that the final result is already persisted.
        repository.save(result);

        PipelineExecutionSnapshot persistedFinal =
                repository.findSnapshotByExecutionId(executionId)
                        .orElseThrow(() ->
                                new AssertionError(
                                        "Final audit record was not found"));

        assertEquals(executionId, persistedFinal.executionId());
        assertEquals(pipelineId, persistedFinal.pipelineId());
        assertEquals(PipelineStatus.SUCCEEDED, persistedFinal.status());
        assertEquals(startedAt, persistedFinal.startedAt());
        assertEquals(finishedAt, persistedFinal.finishedAt());
        assertTrue(persistedFinal.finished());

        PipelineExecutionResult persistedResult =
                repository.findByExecutionId(executionId)
                        .orElseThrow(() ->
                                new AssertionError(
                                        "Execution result was not found"));

        assertEquals(executionId, persistedResult.executionId());
        assertEquals(PipelineStatus.SUCCEEDED, persistedResult.status());
        assertEquals(finishedAt, persistedResult.finishedAt());

        assertNotNull(persistedResult.duration());
    }
}
