package com.flowforge.etl.connectors.database.postgresql;

import com.flowforge.etl.messaging.outbox.PipelineExecutionOutboxMessage;
import com.flowforge.etl.messaging.request.PipelineExecutionRequest;
import com.flowforge.etl.messaging.serialization.PipelineExecutionRequestJsonCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PostgresPipelineExecutionRequestOutboxIntegrationTest {

    private final PipelineExecutionRequestJsonCodec codec =
            new PipelineExecutionRequestJsonCodec();
    private final List<UUID> createdExecutionIds = new ArrayList<>();

    @AfterEach
    void cleanUpTestRequests() throws SQLException {
        if (createdExecutionIds.isEmpty() || !PostgresConnectionFactory.isConfigured()) {
            return;
        }

        try (Connection connection = PostgresConnectionFactory.openConnection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement deleteOutbox = connection.prepareStatement("""
                         DELETE FROM public.ETLOutboxMessage WHERE ExecutionId = ?
                         """);
                 PreparedStatement deleteRequest = connection.prepareStatement("""
                         DELETE FROM public.ETLPipelineExecutionRequest WHERE ExecutionId = ?
                         """)) {
                for (UUID executionId : createdExecutionIds) {
                    deleteOutbox.setString(1, executionId.toString());
                    deleteOutbox.executeUpdate();
                    deleteRequest.setString(1, executionId.toString());
                    deleteRequest.executeUpdate();
                }
                connection.commit();
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            }
        } finally {
            createdExecutionIds.clear();
        }
    }

    @Test
    void shouldAtomicallyEnqueueIdempotentlyAndTrackOutboxDelivery() {
        Assumptions.assumeTrue(
                PostgresConnectionFactory.isConfigured(),
                "PostgreSQL integration test requires database environment variables");

        PostgresPipelineExecutionRequestOutbox outbox =
                new PostgresPipelineExecutionRequestOutbox(codec);
        PipelineExecutionRequest request = new PipelineExecutionRequest(
                UUID.randomUUID(),
                "cash",
                Map.of("sourceFile", "cash_valid.csv", "outputDir", "/tmp/out"),
                Instant.now());
        createdExecutionIds.add(request.executionId());

        outbox.enqueue(request);
        // A retry with the same execution ID and value must not create a second row.
        outbox.enqueue(request);

        List<PipelineExecutionOutboxMessage> pending =
                outbox.findPending(100);
        List<PipelineExecutionOutboxMessage> matching = pending.stream()
                .filter(message -> message.messageId().equals(request.executionId()))
                .toList();

        assertEquals(1, matching.size());
        assertEquals(request, matching.get(0).request());
        assertEquals(0, matching.get(0).publishAttempts());
        assertTrue(outbox.recordPublishFailure(
                request.executionId(), "Temporary broker failure"));

        PipelineExecutionOutboxMessage failedAttempt = outbox.findPending(100).stream()
                .filter(message -> message.messageId().equals(request.executionId()))
                .findFirst().orElseThrow();
        assertEquals(1, failedAttempt.publishAttempts());
        assertEquals("Temporary broker failure", failedAttempt.lastError());

        Instant publishedAt = Instant.now();
        assertTrue(outbox.markPublished(request.executionId(), publishedAt));
        assertFalse(outbox.markPublished(request.executionId(), publishedAt));
        assertFalse(outbox.findPending(100).stream()
                .anyMatch(message -> message.messageId().equals(request.executionId())));
    }

    @Test
    void shouldRejectReusingExecutionIdForDifferentRequestContent() {
        Assumptions.assumeTrue(
                PostgresConnectionFactory.isConfigured(),
                "PostgreSQL integration test requires database environment variables");

        PostgresPipelineExecutionRequestOutbox outbox =
                new PostgresPipelineExecutionRequestOutbox(codec);
        UUID executionId = UUID.randomUUID();
        createdExecutionIds.add(executionId);
        outbox.enqueue(new PipelineExecutionRequest(
                executionId, "cash",
                Map.of("sourceFile", "cash_invalid_currency.csv"), Instant.now()));

        PipelineExecutionRequest conflicting = new PipelineExecutionRequest(
                executionId, "cash",
                Map.of("sourceFile", "cash_invalid_amount.csv"), Instant.now());

        assertThrows(IllegalStateException.class, () -> outbox.enqueue(conflicting));
    }

    @Test
    void shouldRejectInvalidBatchSize() {
        PostgresPipelineExecutionRequestOutbox outbox =
                new PostgresPipelineExecutionRequestOutbox(codec);
        assertThrows(IllegalArgumentException.class, () -> outbox.findPending(0));
    }
}
