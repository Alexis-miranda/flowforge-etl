package com.flowforge.etl.worker;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import com.flowforge.etl.application.request.PipelineExecutionRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DrainingRequestHandlerTest {

    private static final PipelineExecutionRequest REQUEST = new PipelineExecutionRequest(
            UUID.randomUUID(), "cash", Map.of(), Instant.parse("2026-12-01T10:00:00Z"));

    @Test
    void shutdownWaitsForTheRequestInProgress() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        DrainingRequestHandler handler = new DrainingRequestHandler(request -> {
            started.countDown();
            release.await();
        });
        Thread worker = new Thread(() -> {
            try {
                handler.handle(REQUEST);
            } catch (Exception ignored) {
            }
        });
        worker.start();
        assertTrue(started.await(5, TimeUnit.SECONDS));

        CountDownLatch drained = new CountDownLatch(1);
        Thread shutdown = new Thread(() -> {
            handler.awaitIdle();
            drained.countDown();
        });
        shutdown.start();

        assertFalse(drained.await(200, TimeUnit.MILLISECONDS), "shutdown must wait");
        release.countDown();
        assertTrue(drained.await(5, TimeUnit.SECONDS));
        assertEquals(0, handler.activeRequests());
    }

    @Test
    void aFailingRequestIsNotCountedAsInProgress() {
        DrainingRequestHandler handler = new DrainingRequestHandler(request -> {
            throw new IllegalStateException("boom");
        });

        try {
            handler.handle(REQUEST);
        } catch (Exception expected) {
            // The consumer decides retry or dead-letter; the counter must still go down.
        }

        assertEquals(0, handler.activeRequests());
    }
}
