package com.flowforge.etl.cash.results;

import java.util.List;

/**
 * Reads the Cash rows retained for a source file. This used to be part of the engine's
 * execution repository; it is a Cash query, so it lives in the Cash module.
 */
public interface CashResultsRepository {

    /** All accepted and rejected rows retained in the master audit table, by source row. */
    List<PersistedCashRecord> findCashRecords(String sourceFile);

    /** Rejected rows retained in the master audit table, by source row. */
    List<RejectedCashRecord> findRejectedCashRecords(String sourceFile);
}
