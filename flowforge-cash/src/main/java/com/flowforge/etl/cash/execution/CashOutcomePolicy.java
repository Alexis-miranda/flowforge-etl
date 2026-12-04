package com.flowforge.etl.cash.execution;

import com.flowforge.etl.core.outcome.ContextReader;
import com.flowforge.etl.core.outcome.OutcomeDecision;
import com.flowforge.etl.core.outcome.OutcomePolicy;
import com.flowforge.etl.core.outcome.RecordCounts;

import java.util.Optional;

/**
 * Business outcome rules of the Cash pipeline, moved out of the generic engine.
 *
 * <ul>
 *   <li>When validation fails (every row rejected, or no data rows), {@code persist-cash} still
 *       runs so the rejected rows are kept; the execution then fails, attributed to
 *       {@code validate-cash}, and publication is skipped.</li>
 *   <li>Rejected and valid rows together make a PARTIAL_SUCCESS.</li>
 *   <li>Rejected rows without any valid row make a FAILED execution.</li>
 * </ul>
 *
 * <p>The values come from {@link com.flowforge.etl.cash.validation.CashValidator}.
 */
public final class CashOutcomePolicy implements OutcomePolicy {

    public static final String VALIDATE_STEP_ID = "validate-cash";
    public static final String PERSIST_STEP_ID = "persist-cash";

    static final String TOTAL_RECORDS = "cash.totalRecords";
    static final String VALID_RECORDS = "cash.validRecords";
    static final String REJECTED_RECORDS = "cash.rejectedRecords";
    static final String PROCESSING_STATUS = "cash.processingStatus";
    static final String VALIDATION_ERROR_MESSAGE = "cash.validationErrorMessage";

    @Override
    public Optional<OutcomeDecision.Failed> afterStep(String stepId, ContextReader context) {
        if (PERSIST_STEP_ID.equals(stepId)
                && "FAILED".equals(context.get(PROCESSING_STATUS, String.class))) {
            String validationError = context.get(VALIDATION_ERROR_MESSAGE, String.class);
            return Optional.of(new OutcomeDecision.Failed(VALIDATE_STEP_ID,
                    validationError == null ? "Cash validation failed" : validationError));
        }
        return Optional.empty();
    }

    @Override
    public OutcomeDecision afterAllSteps(ContextReader context) {
        Integer rejected = context.get(REJECTED_RECORDS, Integer.class);
        Integer valid = context.get(VALID_RECORDS, Integer.class);
        if (rejected != null && rejected > 0 && valid != null && valid == 0) {
            return new OutcomeDecision.Failed(VALIDATE_STEP_ID, "Cash validation rejected all "
                    + rejected + " record(s); no valid records were available to publish");
        }
        if (rejected != null && rejected > 0 && valid != null && valid > 0) {
            return OutcomeDecision.PARTIALLY_SUCCEEDED;
        }
        return OutcomeDecision.SUCCEEDED;
    }

    @Override
    public RecordCounts recordCounts(ContextReader context) {
        return new RecordCounts(
                valueOrZero(context.get(TOTAL_RECORDS, Integer.class)),
                valueOrZero(context.get(VALID_RECORDS, Integer.class)),
                valueOrZero(context.get(REJECTED_RECORDS, Integer.class)));
    }

    private static int valueOrZero(Integer value) {
        return value == null ? 0 : value;
    }

    @Override
    public String toString() {
        return "CashOutcomePolicy";
    }
}
