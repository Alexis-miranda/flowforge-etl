package com.flowforge.etl.infra.postgres;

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

class PostgresPipelineExecutionRequestOutboxIntegrationTest {

    private final PipelineExecutionRequestJsonCodec codec =
            new PipelineExecutionRequestJsonCodec();
    private final List<UUID> createdExecutionIds = new ArrayList<>();

    @AfterEach
    void cleanUpTestRequests() throws SQLException {
        if (createdExecutionIds.isEmpty() || !PostgresTestDatabase.isAvailable()) {
            return;
        }

        try (Connection connection = PostgresTestDatabase.openConnection()) {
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
                PostgresTestDatabase.isAvailable(),
                "PostgreSQL integration test requires database environment variables");

        PostgresPipelineExecutionRequestOutbox outbox =
                new PostgresPipelineExecutionRequestOutbox(PostgresTestDatabase.dataSource(), codec);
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
                PostgresTestDatabase.isAvailable(),
                "PostgreSQL integration test requires database environment variables");

        PostgresPipelineExecutionRequestOutbox outbox =
                new PostgresPipelineExecutionRequestOutbox(PostgresTestDatabase.dataSource(), codec);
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
                new PostgresPipelineExecutionRequestOutbox(PostgresTestDatabase.dataSource(), codec);
        assertThrows(IllegalArgumentException.class, () -> outbox.findPending(0));
    }

    @Test
    void concurrentDispatchersShouldNeverClaimTheSameMessage() throws Exception {
        Assumptions.assumeTrue(
                PostgresTestDatabase.isAvailable(),
                "PostgreSQL integration test requires database environment variables");
        PostgresPipelineExecutionRequestOutbox outbox =
                new PostgresPipelineExecutionRequestOutbox(PostgresTestDatabase.dataSource(), codec);
        java.util.Set<UUID> ours = new java.util.HashSet<>();
        for (int index = 0; index < 40; index++) {
            ours.add(enqueue(outbox).executionId());
        }

        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        List<java.util.concurrent.Future<List<PipelineExecutionOutboxMessage>>> claims = new ArrayList<>();
        try {
            for (int dispatcher = 0; dispatcher < 4; dispatcher++) {
                String claimant = "it-dispatcher-" + dispatcher;
                claims.add(pool.submit(() -> {
                    start.await();
                    List<PipelineExecutionOutboxMessage> claimed = new ArrayList<>();
                    for (int pass = 0; pass < 10; pass++) {
                        claimed.addAll(outbox.claimPending(5, claimant, java.time.Duration.ofMinutes(1)));
                    }
                    return claimed;
                }));
            }
            start.countDown();
            List<UUID> claimedOfOurs = new ArrayList<>();
            for (var claim : claims) {
                claim.get(30, java.util.concurrent.TimeUnit.SECONDS).stream()
                        .map(PipelineExecutionOutboxMessage::messageId)
                        .filter(ours::contains)
                        .forEach(claimedOfOurs::add);
            }
            assertEquals(claimedOfOurs.size(), new java.util.HashSet<>(claimedOfOurs).size(),
                    "a message was claimed by two dispatchers");
            assertEquals(ours, new java.util.HashSet<>(claimedOfOurs), "every message must be claimed once");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void claimsShouldBeReleasedByFailuresAndExpireWhenADispatcherDies() throws Exception {
        Assumptions.assumeTrue(
                PostgresTestDatabase.isAvailable(),
                "PostgreSQL integration test requires database environment variables");
        PostgresPipelineExecutionRequestOutbox outbox =
                new PostgresPipelineExecutionRequestOutbox(PostgresTestDatabase.dataSource(), codec);
        UUID released = enqueue(outbox).executionId();
        UUID expiring = enqueue(outbox).executionId();

        assertTrue(claimedIds(outbox, "first", java.time.Duration.ofMinutes(1)).contains(released));
        assertFalse(claimedIds(outbox, "second", java.time.Duration.ofMinutes(1)).contains(released),
                "a live claim must hide the message from other dispatchers");
        assertTrue(outbox.recordPublishFailure(released, "broker unavailable"));
        assertTrue(claimedIds(outbox, "second", java.time.Duration.ofMinutes(1)).contains(released),
                "a failed publish must release the claim");

        // Simulates a dispatcher that crashed: its claim expires and another one takes over.
        setClaimExpiry(expiring, Instant.now().minusSeconds(5));
        assertTrue(claimedIds(outbox, "third", java.time.Duration.ofMinutes(1)).contains(expiring));
        assertTrue(outbox.markPublished(expiring, Instant.now()));
        assertFalse(claimedIds(outbox, "fourth", java.time.Duration.ofMillis(1)).contains(expiring),
                "published messages are never claimed again");
    }

    private PipelineExecutionRequest enqueue(PostgresPipelineExecutionRequestOutbox outbox) {
        PipelineExecutionRequest request = new PipelineExecutionRequest(
                UUID.randomUUID(), "cash", Map.of("sourceFile", "claim-it.csv"), Instant.now());
        createdExecutionIds.add(request.executionId());
        outbox.enqueue(request);
        return request;
    }

    private static java.util.Set<UUID> claimedIds(
            PostgresPipelineExecutionRequestOutbox outbox, String claimant, java.time.Duration duration) {
        java.util.Set<UUID> ids = new java.util.HashSet<>();
        // Large batch so messages left over by other tests cannot hide ours.
        outbox.claimPending(10_000, claimant, duration).forEach(message -> ids.add(message.messageId()));
        return ids;
    }

    private static void setClaimExpiry(UUID messageId, Instant claimedUntil) throws SQLException {
        try (Connection connection = PostgresTestDatabase.openConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE public.ETLOutboxMessage SET ClaimedBy = 'crashed', ClaimedUntil = ? WHERE MessageId = ?")) {
            statement.setTimestamp(1, java.sql.Timestamp.from(claimedUntil));
            statement.setString(2, messageId.toString());
            assertEquals(1, statement.executeUpdate());
        }
    }
}
