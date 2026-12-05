package com.flowforge.etl.worker;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.time.Duration;

/**
 * Worker settings, bound from {@code flowforge.worker.*} (see application.properties for
 * the environment variables behind each one). Validated once at startup.
 */
@ConfigurationProperties("flowforge.worker")
public record WorkerProperties(
        String id,
        int prefetch,
        int maxRetries,
        Duration retryDelay,
        Duration retryConfirmTimeout,
        Duration leaseDuration,
        Duration leaseRenewalInterval,
        Rabbit rabbitmq,
        Dispatcher dispatcher,
        Path uploadDir,
        Path outputDir) {

    public WorkerProperties {
        requireText(id, "flowforge.worker.id");
        if (prefetch < 1) {
            throw new IllegalArgumentException("flowforge.worker.prefetch must be positive");
        }
        if (maxRetries < 0) {
            throw new IllegalArgumentException("flowforge.worker.max-retries must not be negative");
        }
        requirePositive(retryDelay, "flowforge.worker.retry-delay");
        requirePositive(retryConfirmTimeout, "flowforge.worker.retry-confirm-timeout");
        requirePositive(leaseDuration, "flowforge.worker.lease-duration");
        requirePositive(leaseRenewalInterval, "flowforge.worker.lease-renewal-interval");
        if (leaseRenewalInterval.compareTo(leaseDuration) >= 0) {
            throw new IllegalArgumentException(
                    "Lease renewal interval must be shorter than the lease duration");
        }
        if (rabbitmq == null || dispatcher == null) {
            throw new IllegalArgumentException("RabbitMQ and dispatcher settings are required");
        }
        // The only directories a request may point the worker at; see
        // CashPipelineExecutionRequestResolver. They must match the API's upload/output dirs.
        if (uploadDir == null || outputDir == null) {
            throw new IllegalArgumentException(
                    "flowforge.worker.upload-dir and flowforge.worker.output-dir must be set");
        }
    }

    public record Rabbit(
            String uri,
            String queue,
            String retryQueue,
            String deadLetterQueue,
            String deadLetterExchange) {

        public Rabbit {
            requireText(uri, "flowforge.worker.rabbitmq.uri (FLOWFORGE_RABBITMQ_URI)");
            requireText(queue, "flowforge.worker.rabbitmq.queue");
            requireText(retryQueue, "flowforge.worker.rabbitmq.retry-queue");
            requireText(deadLetterQueue, "flowforge.worker.rabbitmq.dead-letter-queue");
        }
    }

    public record Dispatcher(
            boolean enabled,
            int batchSize,
            Duration interval,
            Duration claimDuration,
            Duration publishConfirmTimeout) {

        public Dispatcher {
            if (batchSize < 1) {
                throw new IllegalArgumentException(
                        "flowforge.worker.dispatcher.batch-size must be positive");
            }
            requirePositive(interval, "flowforge.worker.dispatcher.interval");
            requirePositive(claimDuration, "flowforge.worker.dispatcher.claim-duration");
            requirePositive(publishConfirmTimeout,
                    "flowforge.worker.dispatcher.publish-confirm-timeout");
        }
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must be set");
        }
    }

    private static void requirePositive(Duration value, String name) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }
}
