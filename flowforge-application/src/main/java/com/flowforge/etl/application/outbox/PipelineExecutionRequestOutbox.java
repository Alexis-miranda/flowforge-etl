package com.flowforge.etl.application.outbox;

import java.time.Duration;

import com.flowforge.etl.application.request.PipelineExecutionRequest;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Durable store for accepted pipeline requests and their delivery state.
 *
 * <p>{@link #enqueue(PipelineExecutionRequest)} must persist the request and
 * its outbox entry atomically. Re-enqueuing the same execution ID and identical
 * request is idempotent; reusing the ID for different request content is an error.</p>
 */
public interface PipelineExecutionRequestOutbox {

    /**
     * Finds the accepted request and its current broker-delivery state.
     * Repositories that do not expose request lookup may keep the default empty result.
     */
    default Optional<PipelineExecutionRequestStatus> findRequestStatus(UUID executionId) {
        return Optional.empty();
    }

    /**
     * Finds the most recently accepted requests, newest first.
     * Implementations that do not support request history may return an empty list.
     */
    default List<PipelineExecutionRequestStatus> findRecentRequests(int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("Limit must be greater than zero");
        }
        return List.of();
    }

    /** Atomically stores a request and its pending delivery record. */
    void enqueue(PipelineExecutionRequest request);

    /** Returns pending messages in creation order, up to the requested batch size. */
    List<PipelineExecutionOutboxMessage> findPending(int batchSize);

    /**
     * Claims up to {@code batchSize} pending messages for one dispatcher, in creation order.
     * A claimed message is not returned to another claimant until the claim expires or is
     * released by {@link #markPublished} or {@link #recordPublishFailure}.
     *
     * <p>The default delegates to {@link #findPending(int)} and does not protect against
     * concurrent dispatchers; adapters that can claim atomically override it.</p>
     */
    default List<PipelineExecutionOutboxMessage> claimPending(
            int batchSize, String claimant, Duration claimDuration) {
        return findPending(batchSize);
    }

    /** Marks a pending message as published and releases its claim; false if no longer pending. */
    boolean markPublished(UUID messageId, Instant publishedAt);

    /** Records a failed publish attempt and releases the claim so the message is retried. */
    boolean recordPublishFailure(UUID messageId, String errorMessage);
}
