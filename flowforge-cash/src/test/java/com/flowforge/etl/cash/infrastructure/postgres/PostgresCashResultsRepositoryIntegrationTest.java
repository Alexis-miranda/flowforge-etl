package com.flowforge.etl.cash.infrastructure.postgres;

import com.flowforge.etl.cash.results.PersistedCashRecord;
import com.flowforge.etl.cash.results.RejectedCashRecord;
import com.flowforge.etl.infra.postgres.PostgresTestDatabase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PostgresCashResultsRepositoryIntegrationTest {

    private final String sourceFile = "results-it-" + UUID.randomUUID() + ".csv";

    @BeforeEach
    void requirePostgres() {
        Assumptions.assumeTrue(PostgresTestDatabase.isAvailable(),
                "PostgreSQL integration skipped: configure FLOWFORGE_DB_JDBC_URL, "
                        + "FLOWFORGE_DB_USER and FLOWFORGE_DB_PASSWORD");
    }

    @AfterEach
    void deleteRows() throws SQLException {
        try (Connection connection = PostgresTestDatabase.openConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "DELETE FROM public.T_MASTER_CASH WHERE SourceFile = ?")) {
            statement.setString(1, sourceFile);
            statement.executeUpdate();
        }
    }

    @Test
    void shouldReadRetainedRowsBySourceRowAndOnlyRejectedOnesForTheRejectedQuery() throws SQLException {
        insert(2, "ACC002", "ADJ002", "XYZ", null, "ACC002,ADJ002,XYZ,1", "REJECTED", "Unsupported currency: XYZ");
        insert(1, "ACC001", "ADJ001", "EUR", "150.50", "ACC001,ADJ001,EUR,150.50", "ACCEPTED", null);

        PostgresCashResultsRepository repository = new PostgresCashResultsRepository(PostgresTestDatabase.dataSource());
        List<PersistedCashRecord> all = repository.findCashRecords(sourceFile);
        List<RejectedCashRecord> rejected = repository.findRejectedCashRecords(sourceFile);

        assertEquals(List.of(1L, 2L), all.stream().map(PersistedCashRecord::sourceRowNumber).toList());
        assertEquals("ACCEPTED", all.get(0).processingStatus());
        assertEquals("150.5000", all.get(0).amount());
        assertEquals(1, rejected.size());
        assertEquals("ACC002", rejected.get(0).accountCode());
        assertEquals("Unsupported currency: XYZ", rejected.get(0).rejectionReason());
    }

    private void insert(long row, String account, String adjustment, String currency, String amount,
                        String raw, String status, String reason) throws SQLException {
        try (Connection connection = PostgresTestDatabase.openConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO public.T_MASTER_CASH
                         (SourceFile, SourceRowNumber, AccountCode, AdjustmentId, Currency, Amount,
                          RawRecord, ProcessingStatus, RejectionReason)
                     VALUES (?, ?, ?, ?, ?, CAST(? AS NUMERIC), ?, ?, ?)
                     """)) {
            statement.setString(1, sourceFile);
            statement.setLong(2, row);
            statement.setString(3, account);
            statement.setString(4, adjustment);
            statement.setString(5, currency);
            statement.setString(6, amount);
            statement.setString(7, raw);
            statement.setString(8, status);
            statement.setString(9, reason);
            statement.executeUpdate();
        }
    }
}
