package com.flowforge.etl.connectors.database.sqlserver;

import com.flowforge.etl.application.outbox.PipelineExecutionOutboxMessage;
import com.flowforge.etl.application.request.PipelineExecutionRequest;
import com.flowforge.etl.infra.rabbitmq.serialization.PipelineExecutionRequestJsonCodec;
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

class SqlServerPipelineExecutionRequestOutboxIntegrationTest {

    private final PipelineExecutionRequestJsonCodec codec =
            new PipelineExecutionRequestJsonCodec();
    private final List<UUID> createdExecutionIds = new ArrayList<>();

    @AfterEach
    void cleanUpTestRequests() throws SQLException {
        if (createdExecutionIds.isEmpty() || !SqlServerConnectionFactory.isConfigured()) {
            return;
        }

        try (Connection connection = SqlServerConnectionFactory.openConnection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement deleteOutbox = connection.prepareStatement("""
                         DELETE FROM dbo.ETLOutboxMessage WHERE ExecutionId = ?
                         """);
                 PreparedStatement deleteRequest = connection.prepareStatement("""
                         DELETE FROM dbo.ETLPipelineExecutionRequest WHERE ExecutionId = ?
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
                SqlServerConnectionFactory.isConfigured(),
                "SQL Server integration test requires database environment variables");

        SqlServerPipelineExecutionRequestOutbox outbox =
                new SqlServerPipelineExecutionRequestOutbox(codec);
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
                SqlServerConnectionFactory.isConfigured(),
                "SQL Server integration test requires database environment variables");

        SqlServerPipelineExecutionRequestOutbox outbox =
                new SqlServerPipelineExecutionRequestOutbox(codec);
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
        SqlServerPipelineExecutionRequestOutbox outbox =
                new SqlServerPipelineExecutionRequestOutbox(codec);
        assertThrows(IllegalArgumentException.class, () -> outbox.findPending(0));
    }
}
