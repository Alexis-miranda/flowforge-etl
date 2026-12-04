package com.flowforge.etl.worker;

import com.flowforge.etl.application.processing.PipelineExecutionRequestHandler;
import com.flowforge.etl.application.request.PipelineExecutionRequest;

import java.util.Objects;

/**
 * Counts in-flight requests so that shutdown can wait for them to finish before the
 * lease scheduler and the broker connection are closed.
 */
final class DrainingRequestHandler implements PipelineExecutionRequestHandler {

    private final PipelineExecutionRequestHandler delegate;
    private int activeRequests;

    DrainingRequestHandler(PipelineExecutionRequestHandler delegate) {
        this.delegate = Objects.requireNonNull(delegate, "Delegate handler must not be null");
    }

    @Override
    public void handle(PipelineExecutionRequest request) throws Exception {
        synchronized (this) {
            activeRequests++;
        }
        try {
            delegate.handle(request);
        } finally {
            synchronized (this) {
                activeRequests--;
                notifyAll();
            }
        }
    }

    synchronized void awaitIdle() {
        boolean interrupted = false;
        while (activeRequests > 0) {
            try {
                wait();
            } catch (InterruptedException ignored) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    synchronized int activeRequests() {
        return activeRequests;
    }
}
