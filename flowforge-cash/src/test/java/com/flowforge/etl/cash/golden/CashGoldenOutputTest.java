package com.flowforge.etl.cash.golden;

import com.flowforge.etl.cash.delivery.CashFrontCsvPrepareLoader;
import com.flowforge.etl.cash.execution.CashPipelineDefinitionFactory;
import com.flowforge.etl.cash.validation.CashValidator;
import com.flowforge.etl.connectors.file.csv.CsvExtractor;
import com.flowforge.etl.core.domain.PipelineDefinition;
import com.flowforge.etl.core.domain.PipelineStep;
import com.flowforge.etl.core.domain.StepConfiguration;
import com.flowforge.etl.core.domain.StepType;
import com.flowforge.etl.core.execution.PipelineExecutionContext;
import com.flowforge.etl.core.execution.PipelineExecutionResult;
import com.flowforge.etl.core.execution.PipelineExecutor;
import com.flowforge.etl.core.execution.StepExecutor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Characterization ("golden") test for the Cash business output.
 *
 * <p>It runs the production extract, validate and prepare steps, exactly as
 * {@link CashPipelineDefinitionFactory} configures them, over a fixed input and
 * compares the FRONT payload byte for byte, plus every rejection reason, with
 * files recorded before the architecture refactor. Persistence and publication
 * are left out on purpose: they need PostgreSQL and do not change the payload.
 *
 * <p>If this test fails during a refactor, the refactor changed business output.
 * Update the golden files only for an intentional, reviewed business change.
 */
class CashGoldenOutputTest {

    private static final String FIXED_TIMESTAMP = "20260101_120000";
    private static final String DEFAULT_COLUMNS = "accountCode,currency,amount";

    @TempDir
    Path tempDir;

    @Test
    void shouldProduceTheRecordedFrontPayloadAndRejections() throws IOException {
        Path input = tempDir.resolve("cash-golden-input.csv");
        Files.write(input, resource("input.csv"));
        Path outputDirectory = tempDir.resolve("output");

        PipelineDefinition production = CashPipelineDefinitionFactory.create(
                "cash-golden", input, "BNYM", outputDirectory, DEFAULT_COLUMNS, "cash-golden-input.csv");
        CapturingStep capture = new CapturingStep();
        PipelineExecutionResult result = new PipelineExecutor(List.of(
                new CsvExtractor(), new CashValidator(), new CashFrontCsvPrepareLoader(), capture))
                .execute(withoutDatabaseSteps(production));

        assertEquals(12, result.totalRecords());
        assertEquals(5, result.validRecords());
        assertEquals(7, result.rejectedRecords());
        assertEquals("newcash_BNYM_" + FIXED_TIMESTAMP + ".csv", capture.values.get("cashFrontOutputFileName"));
        assertEquals(
                new String(resource("expected-front.csv"), StandardCharsets.UTF_8),
                new String((byte[]) capture.values.get("cashFrontPayload"), StandardCharsets.UTF_8));
        assertEquals(
                new String(resource("expected-rejections.csv"), StandardCharsets.UTF_8),
                rejectionsAsCsv(capture.values.get("rejectedCash")));
    }

    /** Keeps extract, validate and prepare; pins the timestamp; replaces the database steps with a capture. */
    private static PipelineDefinition withoutDatabaseSteps(PipelineDefinition production) {
        List<PipelineStep> steps = new ArrayList<>();
        for (PipelineStep step : production.steps()) {
            switch (step.id()) {
                case "extract-cash", "validate-cash" -> steps.add(step);
                case "prepare-front-cash" -> {
                    Map<String, String> properties = new HashMap<>(step.configuration().properties());
                    properties.put("timestamp", FIXED_TIMESTAMP);
                    steps.add(new PipelineStep(step.id(), step.name(), step.type(), step.order(),
                            new StepConfiguration(properties)));
                }
                default -> { }
            }
        }
        steps.add(new PipelineStep("capture", "Capture context", StepType.LOAD, steps.size() + 1,
                new StepConfiguration(Map.of("connector", "golden-capture"))));
        return new PipelineDefinition(production.id(), production.name(), production.description(), steps,
                production.outcomePolicy());
    }

    private static String rejectionsAsCsv(Object rejected) {
        StringBuilder csv = new StringBuilder("row,accountCode,adjustmentId,rejectionReason\n");
        for (Object item : (List<?>) rejected) {
            Map<?, ?> row = (Map<?, ?>) item;
            csv.append(row.get("_sourceRowNumber")).append(',')
                    .append(row.get("accountCode")).append(',')
                    .append(row.get("adjustmentId")).append(',')
                    .append(row.get("rejectionReason")).append('\n');
        }
        return csv.toString();
    }

    private static byte[] resource(String name) throws IOException {
        try (InputStream stream = CashGoldenOutputTest.class.getResourceAsStream("/golden/cash/" + name)) {
            if (stream == null) {
                throw new IllegalStateException("Missing golden resource " + name);
            }
            return stream.readAllBytes();
        }
    }

    private static final class CapturingStep implements StepExecutor {
        private final Map<String, Object> values = new HashMap<>();

        @Override
        public StepType supportedType() {
            return StepType.LOAD;
        }

        @Override
        public String connectorKey() {
            return "golden-capture";
        }

        @Override
        public void execute(PipelineStep step, PipelineExecutionContext context) {
            for (String key : List.of("cashFrontPayload", "cashFrontOutputFileName", "rejectedCash")) {
                Object value = context.get(key);
                if (value != null) {
                    values.put(key, value);
                }
            }
        }
    }
}
