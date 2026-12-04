package com.flowforge.etl.infra.postgres;

import com.flowforge.etl.application.query.ExecutionSearchCriteria;
import com.flowforge.etl.application.query.ExecutionStatistics;
import com.flowforge.etl.application.query.ExecutionSummary;
import com.flowforge.etl.application.query.Page;
import com.flowforge.etl.application.request.PipelineExecutionRequest;
import com.flowforge.etl.core.domain.PipelineStatus;
import com.flowforge.etl.core.execution.PipelineExecutionSnapshot;
import com.flowforge.etl.infra.rabbitmq.serialization.PipelineExecutionRequestJsonCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Runs against a shared database, so every test uses its own pipeline type and a request
 * time window in 2001 that no other data uses.
 */
class PostgresExecutionQueryRepositoryIntegrationTest {

    private final PipelineExecutionRequestJsonCodec codec = new PipelineExecutionRequestJsonCodec();
    private final List<UUID> created = new ArrayList<>();
    private String pipelineType;
    private Instant windowStart;

    @BeforeEach
    void requireDatabase() {
        Assumptions.assumeTrue(PostgresTestDatabase.isAvailable(), "PostgreSQL is not configured");
        pipelineType = "it-query-" + UUID.randomUUID();
        windowStart = Instant.parse("2001-01-01T00:00:00Z")
                .plus(Duration.ofHours(ThreadLocalRandom.current().nextInt(0, 24 * 300)));
    }

    @AfterEach
    void cleanUp() throws SQLException {
        if (created.isEmpty()) {
            return;
        }
        try (Connection connection = PostgresTestDatabase.openConnection()) {
            for (String table : List.of("ETLStepExecution", "ETLExecution",
                    "ETLOutboxMessage", "ETLPipelineExecutionRequest")) {
                try (PreparedStatement delete = connection.prepareStatement(
                        "DELETE FROM public." + table + " WHERE ExecutionId = ?")) {
                    for (UUID id : created) {
                        delete.setString(1, id.toString());
                        delete.executeUpdate();
                    }
                }
            }
        }
    }

    @Test
    void searchesDerivedStatusesWithFiltersAndPages() {
        Fixture fixture = createQueuedDispatchedAndFinished();
        PostgresExecutionQueryRepository repository = repository();

        Page<ExecutionSummary> all = repository.search(criteria(null, 0, 10));
        assertEquals(3, all.totalItems());
        assertEquals(List.of(fixture.finished, fixture.dispatched, fixture.queued),
                all.items().stream().map(summary -> UUID.fromString(summary.executionId())).toList());
        assertEquals(List.of("PARTIAL_SUCCESS", "DISPATCHED", "QUEUED"),
                all.items().stream().map(ExecutionSummary::status).toList());

        ExecutionSummary finished = all.items().getFirst();
        assertEquals("query-it-pipeline", finished.pipelineId());
        assertEquals(10, finished.totalRecords());
        assertEquals(3, finished.rejectedRecords());
        assertEquals("finished.csv", finished.sourceFile());

        ExecutionSummary queued = all.items().getLast();
        assertNull(queued.pipelineId());
        assertNull(queued.startedAt());

        Page<ExecutionSummary> onlyQueued = repository.search(criteria("QUEUED", 0, 10));
        assertEquals(1, onlyQueued.totalItems());
        assertEquals(fixture.queued.toString(), onlyQueued.items().getFirst().executionId());

        Page<ExecutionSummary> secondPage = repository.search(criteria(null, 1, 2));
        assertEquals(3, secondPage.totalItems());
        assertEquals(1, secondPage.items().size());
        assertEquals(fixture.queued.toString(), secondPage.items().getFirst().executionId());

        Page<ExecutionSummary> beyondTheEnd = repository.search(criteria(null, 5, 2));
        assertEquals(3, beyondTheEnd.totalItems());
        assertEquals(0, beyondTheEnd.items().size());
    }

    @Test
    void computesStatisticsOverTheRequestWindow() {
        createQueuedDispatchedAndFinished();

        ExecutionStatistics statistics = repository().statistics(
                windowStart, windowStart.plus(Duration.ofHours(1)));

        assertEquals(3, statistics.executions());
        assertEquals(Map.of("QUEUED", 1L, "DISPATCHED", 1L, "PARTIAL_SUCCESS", 1L),
                statistics.byStatus());
        assertEquals(Map.of(pipelineType, 3L), statistics.byPipeline());
        assertEquals(10, statistics.totalRecords());
        assertEquals(7, statistics.validRecords());
        assertEquals(3, statistics.rejectedRecords());
        assertEquals(0.3, statistics.rejectionRate(), 1e-9);
    }

    @Test
    void criteriaRejectUnknownStatusesAndOversizedPages() {
        assertThrows(IllegalArgumentException.class, () -> criteria("DONE", 0, 10));
        assertThrows(IllegalArgumentException.class, () -> criteria(null, 0, 101));
    }

    private Fixture createQueuedDispatchedAndFinished() {
        PostgresPipelineExecutionRequestOutbox outbox =
                new PostgresPipelineExecutionRequestOutbox(PostgresTestDatabase.dataSource(), codec);
        UUID queued = enqueue(outbox, windowStart.plusSeconds(1), "queued.csv");
        UUID dispatched = enqueue(outbox, windowStart.plusSeconds(2), "dispatched.csv");
        UUID finished = enqueue(outbox, windowStart.plusSeconds(3), "finished.csv");
        outbox.markPublished(dispatched, Instant.now());
        outbox.markPublished(finished, Instant.now());

        PostgresPipelineExecutionRepository executions =
                new PostgresPipelineExecutionRepository(PostgresTestDatabase.dataSource());
        Instant started = Instant.now();
        executions.start(new PipelineExecutionSnapshot(finished.toString(), "query-it-pipeline",
                PipelineStatus.RUNNING, null, null, started, null));
        executions.update(new PipelineExecutionSnapshot(finished.toString(), "query-it-pipeline",
                PipelineStatus.PARTIAL_SUCCESS, null, null, started, started.plusSeconds(1),
                10, 7, 3));
        return new Fixture(queued, dispatched, finished);
    }

    private UUID enqueue(PostgresPipelineExecutionRequestOutbox outbox, Instant requestedAt,
                         String sourceFile) {
        UUID id = UUID.randomUUID();
        created.add(id);
        outbox.enqueue(new PipelineExecutionRequest(
                id, pipelineType, Map.of("sourceFile", sourceFile), requestedAt));
        return id;
    }

    private ExecutionSearchCriteria criteria(String status, int page, int size) {
        return new ExecutionSearchCriteria(status, pipelineType, null, null, page, size);
    }

    private PostgresExecutionQueryRepository repository() {
        return new PostgresExecutionQueryRepository(PostgresTestDatabase.dataSource(), codec);
    }

    private record Fixture(UUID queued, UUID dispatched, UUID finished) {
    }
}
