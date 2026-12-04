package com.flowforge.etl.application.submission;

import com.flowforge.etl.application.outbox.PipelineExecutionOutboxMessage;
import com.flowforge.etl.application.outbox.PipelineExecutionRequestOutbox;
import com.flowforge.etl.application.pipeline.PipelineDescriptor;
import com.flowforge.etl.application.request.PipelineExecutionRequest;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SubmitExecutionTest {

    private static final PipelineDescriptor DEMO = new PipelineDescriptor(
            "demo", "demo-etl", "Demo", "", List.of(
                    new PipelineDescriptor.Parameter("input", "input file", true),
                    new PipelineDescriptor.Parameter("backOfficeCode", "code", true),
                    new PipelineDescriptor.Parameter("outputDirectory", "output", true),
                    new PipelineDescriptor.Parameter("columns", "optional", false)));


    @Test
    void shouldPersistRequestBeforeReturningAcceptedRequest() {
        Instant now = Instant.parse("2026-11-22T10:00:00Z");
        RecordingOutbox outbox = new RecordingOutbox();
        SubmitExecution service = new SubmitExecution(
                outbox, List.of(DEMO), Clock.fixed(now, ZoneOffset.UTC));

        PipelineExecutionRequest request = service.submit(
                "demo",
                Map.of("input", "/data/input.csv",
                        "backOfficeCode", "BNYM",
                        "outputDirectory", "/data/output"));

        assertNotNull(request.executionId());
        assertEquals("demo", request.pipelineType());
        assertEquals(now, request.requestedAt());
        assertSame(request, outbox.enqueued);
    }

    @Test
    void shouldRejectUnsupportedPipelineType() {
        SubmitExecution service = new SubmitExecution(
                new RecordingOutbox(), List.of(DEMO), Clock.systemUTC());

        assertThrows(IllegalArgumentException.class,
                () -> service.submit("unknown", Map.of()));
    }

    @Test
    void shouldRejectNullParameterValues() {
        SubmitExecution service = new SubmitExecution(
                new RecordingOutbox(), List.of(DEMO), Clock.systemUTC());

        assertThrows(IllegalArgumentException.class,
                () -> service.submit("demo", java.util.Collections.singletonMap("input", null)));
    }

    @Test
    void shouldRejectMissingRequiredParameterAndEnqueueNothing() {
        RecordingOutbox outbox = new RecordingOutbox();
        SubmitExecution service = new SubmitExecution(outbox, List.of(DEMO), Clock.systemUTC());

        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> service.submit("demo", Map.of("input", "/data/in.csv", "backOfficeCode", "B")));
        assertTrue(failure.getMessage().contains("outputDirectory"));
        assertNull(outbox.enqueued);
    }

    private static final class RecordingOutbox implements PipelineExecutionRequestOutbox {
        private PipelineExecutionRequest enqueued;

        @Override
        public void enqueue(PipelineExecutionRequest request) {
            enqueued = request;
        }

        @Override
        public List<PipelineExecutionOutboxMessage> findPending(int batchSize) {
            return List.of();
        }

        @Override
        public boolean markPublished(UUID messageId, Instant publishedAt) {
            return false;
        }

        @Override
        public boolean recordPublishFailure(UUID messageId, String errorMessage) {
            return false;
        }
    }
}
