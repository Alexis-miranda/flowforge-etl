package com.flowforge.etl.core.outcome;

import java.util.Optional;

/**
 * Decides the business outcome of an execution from the values its steps produced.
 *
 * <p>The engine handles technical failures (a step throws) on its own. A policy covers what
 * only the business module knows: when a run is a partial success, when it must stop early
 * even though every step succeeded, and how many records it processed. Each pipeline
 * definition carries its policy, so the engine never looks at business context keys.
 */
public interface OutcomePolicy {

    /**
     * Called after each step that succeeded. Returning a failure stops the execution: the
     * remaining steps are recorded as skipped and the execution is FAILED.
     */
    default Optional<OutcomeDecision.Failed> afterStep(String stepId, ContextReader context) {
        return Optional.empty();
    }

    /** Called once every step has succeeded. */
    OutcomeDecision afterAllSteps(ContextReader context);

    /** Record counts to report for the execution, whatever its outcome. */
    default RecordCounts recordCounts(ContextReader context) {
        return RecordCounts.NONE;
    }

    /** The default policy: an execution succeeds when every step succeeds. */
    static OutcomePolicy allStepsMustSucceed() {
        return AllStepsMustSucceed.INSTANCE;
    }
}

final class AllStepsMustSucceed implements OutcomePolicy {

    static final AllStepsMustSucceed INSTANCE = new AllStepsMustSucceed();

    private AllStepsMustSucceed() {
    }

    @Override
    public OutcomeDecision afterAllSteps(ContextReader context) {
        return OutcomeDecision.SUCCEEDED;
    }

    @Override
    public String toString() {
        return "allStepsMustSucceed";
    }
}
