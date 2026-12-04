package com.flowforge.etl.cash.results;

/** A source cash row retained in the master audit table. */
public record PersistedCashRecord(
        long sourceRowNumber,
        String accountCode,
        String adjustmentId,
        String currency,
        String amount,
        String rawRecord,
        String processingStatus,
        String rejectionReason) { }
