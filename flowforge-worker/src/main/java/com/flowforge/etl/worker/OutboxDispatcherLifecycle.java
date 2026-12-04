package com.flowforge.etl.worker;

import com.flowforge.etl.application.dispatch.PipelineExecutionOutboxDispatcher;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Runs outbox dispatch passes at a fixed delay. Several workers may run it at once:
 * the PostgreSQL outbox claim keeps them from publishing the same message in parallel.
 */
final class OutboxDispatcherLifecycle implements SmartLifecycle {

    private static final Logger LOG = LoggerFactory.getLogger(OutboxDispatcherLifecycle.class);

    private final PipelineExecutionOutboxDispatcher dispatcher;
    private final int batchSize;
    private final Duration interval;
    private final Channel channel;
    private ScheduledExecutorService scheduler;

    OutboxDispatcherLifecycle(
            PipelineExecutionOutboxDispatcher dispatcher,
            int batchSize,
            Duration interval,
            Channel channel) {
        this.dispatcher = dispatcher;
        this.batchSize = batchSize;
        this.interval = interval;
        this.channel = channel;
    }

    @Override
    public synchronized void start() {
        scheduler = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "flowforge-outbox-dispatcher");
            thread.setDaemon(true);
            return thread;
        });
        scheduler.scheduleWithFixedDelay(this::dispatchPass,
                0, interval.toMillis(), TimeUnit.MILLISECONDS);
        LOG.info("Outbox dispatcher started (batch size {}, interval {})", batchSize, interval);
    }

    private void dispatchPass() {
        try {
            dispatcher.dispatchOnce(batchSize);
        } catch (RuntimeException failure) {
            // A failed pass is retried on the next tick; the claim expiry frees its messages.
            LOG.warn("Outbox dispatch pass failed: {}", failure.getMessage());
        }
    }

    @Override
    public synchronized void stop() {
        if (scheduler == null) {
            return;
        }
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(10, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException interrupted) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
        scheduler = null;
        try {
            channel.close();
        } catch (Exception failure) {
            LOG.warn("Could not close the dispatcher channel: {}", failure.getMessage());
        }
    }

    @Override
    public synchronized boolean isRunning() {
        return scheduler != null;
    }
}
