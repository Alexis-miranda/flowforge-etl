package com.flowforge.etl.core.outcome;

import java.util.Objects;

/** Business outcome of an execution whose steps did not throw. */
public sealed interface OutcomeDecision {

    OutcomeDecision SUCCEEDED = new Succeeded();
    OutcomeDecision PARTIALLY_SUCCEEDED = new PartiallySucceeded();

    record Succeeded() implements OutcomeDecision {
    }

    record PartiallySucceeded() implements OutcomeDecision {
    }

    /**
     * The execution fails although no step threw, for example because validation rejected
     * every record. {@code attributedStepId} names the already-succeeded step that explains
     * the failure; the engine falls back to the step that was running when it is unknown.
     */
    record Failed(String attributedStepId, String message) implements OutcomeDecision {
        public Failed {
            Objects.requireNonNull(attributedStepId, "Attributed step id must not be null");
            if (message == null || message.isBlank()) {
                throw new IllegalArgumentException("Failure message must not be blank");
            }
        }
    }
}
