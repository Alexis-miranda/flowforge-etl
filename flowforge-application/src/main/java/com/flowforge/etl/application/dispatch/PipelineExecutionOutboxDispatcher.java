package com.flowforge.etl.application.dispatch;

import java.time.Duration;
import java.util.UUID;

import com.flowforge.etl.application.outbox.PipelineExecutionOutboxMessage;
import com.flowforge.etl.application.outbox.PipelineExecutionRequestOutbox;

import java.time.Clock;
import java.util.List;
import java.util.Objects;

/**
 * Performs one bounded pass over pending requests and publishes them.
 *
 * <p>Messages are claimed before publishing, so several dispatchers (for example several API
 * or worker instances) can run concurrently without publishing the same message in parallel.</p>
 *
 * <p>A message is marked PUBLISHED only after the publisher returns successfully
 * (the RabbitMQ adapter waits for publisher confirmation). If publishing fails,
 * the failure is recorded and the message remains pending for a later pass.
 * A crash after broker confirmation but before the database update can cause
 * redelivery; consumers must therefore be idempotent.</p>
 */
public final class PipelineExecutionOutboxDispatcher {

    private final PipelineExecutionRequestOutbox outbox;
    private final PipelineExecutionRequestPublisher publisher;
    private final Clock clock;
    private final String dispatcherId;
    private final Duration claimDuration;

    /** Uses a random dispatcher id and a one-minute claim. */
    public PipelineExecutionOutboxDispatcher(
            PipelineExecutionRequestOutbox outbox,
            PipelineExecutionRequestPublisher publisher,
            Clock clock) {
        this(outbox, publisher, clock, "dispatcher-" + UUID.randomUUID(), Duration.ofMinutes(1));
    }

    /**
     * @param dispatcherId identifies this dispatcher's claims in the outbox
     * @param claimDuration how long claimed messages stay reserved; must comfortably exceed
     *                      the time needed to publish one batch, including broker confirms
     */
    public PipelineExecutionOutboxDispatcher(
            PipelineExecutionRequestOutbox outbox,
            PipelineExecutionRequestPublisher publisher,
            Clock clock,
            String dispatcherId,
            Duration claimDuration) {
        this.outbox = Objects.requireNonNull(outbox, "Outbox must not be null");
        this.publisher = Objects.requireNonNull(publisher, "Publisher must not be null");
        this.clock = Objects.requireNonNull(clock, "Clock must not be null");
        if (dispatcherId == null || dispatcherId.isBlank()) {
            throw new IllegalArgumentException("Dispatcher id must not be blank");
        }
        if (claimDuration == null || claimDuration.isNegative() || claimDuration.isZero()) {
            throw new IllegalArgumentException("Claim duration must be positive");
        }
        this.dispatcherId = dispatcherId;
        this.claimDuration = claimDuration;
    }

    /**
     * Reads and processes at most {@code batchSize} pending messages.
     * An interruption is recorded as a failed attempt, the interrupt flag is
     * restored, and no further messages are attempted in this pass.
     */
    public OutboxDispatchResult dispatchOnce(int batchSize) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("Batch size must be greater than zero");
        }

        List<PipelineExecutionOutboxMessage> messages =
                outbox.claimPending(batchSize, dispatcherId, claimDuration);
        int attempted = 0;
        int published = 0;
        int failed = 0;
        int interrupted = 0;

        for (PipelineExecutionOutboxMessage message : messages) {
            attempted++;
            try {
                publisher.publish(message.request());
                if (outbox.markPublished(message.messageId(), clock.instant())) {
                    published++;
                } else {
                    // The broker accepted the message but its outbox state changed
                    // concurrently. Do not claim a successful database transition.
                    failed++;
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                recordFailure(message, exception);
                interrupted++;
                break;
            } catch (Exception exception) {
                recordFailure(message, exception);
                failed++;
            }
        }

        return new OutboxDispatchResult(attempted, published, failed, interrupted);
    }

    private void recordFailure(PipelineExecutionOutboxMessage message, Exception failure) {
        String detail = failure.getMessage();
        String error = failure.getClass().getSimpleName()
                + (detail == null || detail.isBlank() ? "" : ": " + detail);
        outbox.recordPublishFailure(message.messageId(), error);
    }
}
