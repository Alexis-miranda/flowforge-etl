package com.flowforge.etl.cash.results;

/** A rejected cash row retained in the master audit table. */
public record RejectedCashRecord(
        long sourceRowNumber,
        String accountCode,
        String adjustmentId,
        String currency,
        String amount,
        String rawRecord,
        String rejectionReason) { }
