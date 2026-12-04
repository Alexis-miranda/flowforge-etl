package com.flowforge.etl.cash.execution;

import com.flowforge.etl.core.domain.PipelineDefinition;
import com.flowforge.etl.core.domain.PipelineStatus;
import com.flowforge.etl.core.domain.PipelineStep;
import com.flowforge.etl.core.domain.StepConfiguration;
import com.flowforge.etl.core.domain.StepType;
import com.flowforge.etl.core.execution.PipelineExecutionContext;
import com.flowforge.etl.core.execution.PipelineExecutionResult;
import com.flowforge.etl.core.execution.PipelineExecutor;
import com.flowforge.etl.core.execution.StepExecutionStatus;
import com.flowforge.etl.core.execution.StepExecutor;
import com.flowforge.etl.core.repository.InMemoryPipelineExecutionRepository;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Cash outcome rules, run through the real engine. These scenarios used to be tested in
 * flowforge-core when the rules lived inside PipelineExecutor; the assertions are unchanged.
 */
class CashOutcomePolicyTest {

    @Test
    void shouldPersistPartialSuccessAndCashRecordCounts() {
        InMemoryPipelineExecutionRepository repository =
                new InMemoryPipelineExecutionRepository();
        StepExecutor validatingExecutor = new StepExecutor() {
            @Override
            public StepType supportedType() {
                return StepType.TRANSFORM;
            }

            @Override
            public void execute(PipelineStep step, PipelineExecutionContext context) {
                context.put("cash.totalRecords", 100);
                context.put("cash.validRecords", 83);
                context.put("cash.rejectedRecords", 17);
            }
        };
        PipelineExecutor executor = new PipelineExecutor(
                List.of(validatingExecutor), null, repository);

        PipelineExecutionResult result = executor.execute(cashPipeline(List.of(
                createStep("validate-cash", StepType.TRANSFORM, 1))));

        assertEquals(PipelineStatus.PARTIAL_SUCCESS, result.status());
        assertEquals(100, result.totalRecords());
        assertEquals(83, result.validRecords());
        assertEquals(17, result.rejectedRecords());
        var snapshot = repository.findSnapshotByExecutionId(result.executionId())
                .orElseThrow();
        assertEquals(PipelineStatus.PARTIAL_SUCCESS, snapshot.status());
        assertEquals(100, snapshot.totalRecords());
        assertEquals(83, snapshot.validRecords());
        assertEquals(17, snapshot.rejectedRecords());
    }

    @Test
    void shouldFailWhenEveryCashRecordIsRejectedWithoutLosingCounts() {
        StepExecutor validatingExecutor = new StepExecutor() {
            @Override
            public StepType supportedType() {
                return StepType.TRANSFORM;
            }

            @Override
            public void execute(PipelineStep step, PipelineExecutionContext context) {
                context.put("cash.totalRecords", 100);
                context.put("cash.validRecords", 0);
                context.put("cash.rejectedRecords", 100);
            }
        };
        PipelineExecutor executor = new PipelineExecutor(List.of(validatingExecutor));

        PipelineExecutionResult result = executor.execute(cashPipeline(List.of(
                createStep("validate-cash", StepType.TRANSFORM, 1))));

        assertEquals(PipelineStatus.FAILED, result.status());
        assertEquals("validate-cash", result.failedStepId());
        assertEquals(100, result.totalRecords());
        assertEquals(0, result.validRecords());
        assertEquals(100, result.rejectedRecords());
        assertTrue(result.errorMessage().contains("rejected all 100"));
    }

    @Test
    void shouldPersistAllRejectedCashRowsBeforeFailingAndSkipPublishing() {
        List<String> executedSteps = new ArrayList<>();
        StepExecutor validator = new StepExecutor() {
            @Override
            public StepType supportedType() {
                return StepType.TRANSFORM;
            }

            @Override
            public String connectorKey() {
                return "cash-validator";
            }

            @Override
            public void execute(PipelineStep step, PipelineExecutionContext context) {
                executedSteps.add(step.id());
                context.put("cash.totalRecords", 2);
                context.put("cash.validRecords", 0);
                context.put("cash.rejectedRecords", 2);
                context.put("cash.processingStatus", "FAILED");
                context.put("cash.validationErrorMessage", "2 invalid record(s)");
            }
        };
        StepExecutor prepare = createExecutorWithConnector(
                StepType.LOAD, "cash-front-csv-prepare", executedSteps);
        StepExecutor persist = createExecutorWithConnector(
                StepType.LOAD, "database", executedSteps);
        StepExecutor publish = createExecutorWithConnector(
                StepType.LOAD, "cash-output-publisher", executedSteps);
        PipelineExecutor executor = new PipelineExecutor(
                List.of(validator, prepare, persist, publish));

        PipelineExecutionResult result = executor.execute(cashPipeline(List.of(
                createStepWithConnector("validate-cash", StepType.TRANSFORM, 1, "cash-validator"),
                createStepWithConnector("prepare-front-cash", StepType.LOAD, 2, "cash-front-csv-prepare"),
                createStepWithConnector("persist-cash", StepType.LOAD, 3, "database"),
                createStepWithConnector("publish-front-cash", StepType.LOAD, 4, "cash-output-publisher"))));

        assertEquals(PipelineStatus.FAILED, result.status());
        assertEquals("validate-cash", result.failedStepId());
        assertEquals(2, result.totalRecords());
        assertEquals(0, result.validRecords());
        assertEquals(2, result.rejectedRecords());
        assertEquals(List.of(
                "validate-cash", "prepare-front-cash", "persist-cash"), executedSteps);
        assertEquals(StepExecutionStatus.SUCCEEDED, result.stepHistory().get(2).status());
        assertEquals(StepExecutionStatus.SKIPPED, result.stepHistory().get(3).status());
    }

    @Test
    void shouldPersistEmptyInputOutcomeAndSkipPublishing() {
        List<String> executedSteps = new ArrayList<>();
        StepExecutor validator = new StepExecutor() {
            @Override
            public StepType supportedType() {
                return StepType.TRANSFORM;
            }

            @Override
            public String connectorKey() {
                return "cash-validator";
            }

            @Override
            public void execute(PipelineStep step, PipelineExecutionContext context) {
                executedSteps.add(step.id());
                context.put("cash.totalRecords", 0);
                context.put("cash.validRecords", 0);
                context.put("cash.rejectedRecords", 0);
                context.put("cash.processingStatus", "FAILED");
                context.put("cash.validationErrorMessage",
                        "Cash validation failed: input contains no data records");
            }
        };
        StepExecutor prepare = createExecutorWithConnector(
                StepType.LOAD, "cash-front-csv-prepare", executedSteps);
        StepExecutor persist = createExecutorWithConnector(
                StepType.LOAD, "database", executedSteps);
        StepExecutor publish = createExecutorWithConnector(
                StepType.LOAD, "cash-output-publisher", executedSteps);
        PipelineExecutor executor = new PipelineExecutor(
                List.of(validator, prepare, persist, publish));

        PipelineExecutionResult result = executor.execute(cashPipeline(List.of(
                createStepWithConnector("validate-cash", StepType.TRANSFORM, 1, "cash-validator"),
                createStepWithConnector("prepare-front-cash", StepType.LOAD, 2, "cash-front-csv-prepare"),
                createStepWithConnector("persist-cash", StepType.LOAD, 3, "database"),
                createStepWithConnector("publish-front-cash", StepType.LOAD, 4, "cash-output-publisher"))));

        assertEquals(PipelineStatus.FAILED, result.status());
        assertEquals("validate-cash", result.failedStepId());
        assertEquals(0, result.totalRecords());
        assertEquals(0, result.validRecords());
        assertEquals(0, result.rejectedRecords());
        assertTrue(result.errorMessage().contains("no data records"));
        assertEquals(List.of(
                "validate-cash", "prepare-front-cash", "persist-cash"), executedSteps);
        assertEquals(StepExecutionStatus.SUCCEEDED, result.stepHistory().get(2).status());
        assertEquals(StepExecutionStatus.SKIPPED, result.stepHistory().get(3).status());
    }

    private StepExecutor createExecutorWithConnector(
            StepType type, String connector, List<String> executedSteps) {
        return new StepExecutor() {
            @Override
            public StepType supportedType() {
                return type;
            }

            @Override
            public String connectorKey() {
                return connector;
            }

            @Override
            public void execute(PipelineStep step, PipelineExecutionContext context) {
                executedSteps.add(step.id());
            }
        };
    }

    private PipelineStep createStepWithConnector(String id, StepType type, int order, String connector) {
        return new PipelineStep(id, id, type, order, new StepConfiguration(Map.of("connector", connector)));
    }

    private PipelineStep createStep(String id, StepType type, int order) {
        return new PipelineStep(id, id, type, order, new StepConfiguration(Map.of()));
    }

    private PipelineDefinition cashPipeline(List<PipelineStep> steps) {
        return new PipelineDefinition(
                "test-pipeline", "Test pipeline", "Pipeline used for unit tests", steps, new CashOutcomePolicy());
    }
}
