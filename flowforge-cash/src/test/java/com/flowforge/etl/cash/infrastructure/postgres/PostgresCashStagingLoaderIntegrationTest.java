package com.flowforge.etl.cash.infrastructure.postgres;

import com.flowforge.etl.infra.postgres.PostgresTestDatabase;

import com.flowforge.etl.core.domain.PipelineStep;
import com.flowforge.etl.core.domain.StepConfiguration;
import com.flowforge.etl.core.domain.StepType;
import com.flowforge.etl.core.execution.PipelineExecutionContext;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PostgresCashStagingLoaderIntegrationTest {

    @Test
    void shouldInsertCashRecordIntoPostgresStaging() throws Exception {
        Assumptions.assumeTrue(
                PostgresTestDatabase.isAvailable(),
                "PostgreSQL integration skipped: configure FLOWFORGE_DB_JDBC_URL, "
                        + "FLOWFORGE_DB_USER and FLOWFORGE_DB_PASSWORD");

        String testId = UUID.randomUUID().toString();
        String accountCode = "TEST-" + testId;
        String sourceFile = "integration-test-" + testId + ".csv";

        try {
            PipelineExecutionContext context =
                    new PipelineExecutionContext();

            context.put("cashRecords", List.of(Map.of(
                    "accountCode", accountCode,
                    "adjustmentId", "ADJ-TEST",
                    "currency", "EUR",
                    "amount", "123.45"
            )));

            PipelineStep step = new PipelineStep(
                    "load-sqlserver",
                    "Load test record into PostgreSQL",
                    StepType.LOAD,
                    1,
                    new StepConfiguration(Map.of(
                            "connector", "database",
                            "inputKey", "cashRecords",
                            "sourceFile", sourceFile
                    ))
            );

            new PostgresCashStagingLoader(PostgresTestDatabase.dataSource()).execute(step, context);

            String querySql = """
                    SELECT AccountCode, AdjustmentId, Currency, Amount, SourceFile
                    FROM public.CashStaging
                    WHERE AccountCode = ? AND SourceFile = ?
                    """;

            try (Connection connection =
                         PostgresTestDatabase.openConnection();
                 PreparedStatement statement =
                         connection.prepareStatement(querySql)) {

                statement.setString(1, accountCode);
                statement.setString(2, sourceFile);

                try (ResultSet resultSet = statement.executeQuery()) {
                    assertTrue(
                            resultSet.next(),
                            "Expected the cash record to be inserted");

                    assertEquals(accountCode,
                            resultSet.getString("AccountCode"));
                    assertEquals("ADJ-TEST",
                            resultSet.getString("AdjustmentId"));
                    assertEquals("EUR",
                            resultSet.getString("Currency"));
                    assertEquals(
                            0,
                            new java.math.BigDecimal("123.45")
                                    .compareTo(resultSet.getBigDecimal("Amount")),
                            "The stored amount should equal 123.45"
                    );
                    assertEquals(sourceFile,
                            resultSet.getString("SourceFile"));

                    assertTrue(
                            !resultSet.next(),
                            "Expected exactly one matching record");
                }
            }
        } finally {
            try (Connection connection =
                         PostgresTestDatabase.openConnection()) {
                connection.setAutoCommit(false);
                try {
                    deleteBySource(connection, "public.T_MASTER_CASH", sourceFile);
                    deleteBySource(connection, "public.CashRejected", sourceFile);
                    deleteBySource(connection, "public.CashStaging", sourceFile);
                    deleteBySource(connection, "public.CashLoadControl", sourceFile);
                    connection.commit();
                } catch (Exception exception) {
                    connection.rollback();
                    throw exception;
                }
            }
        }
    }

    @Test
    void shouldRejectIdenticalContentLoadedUnderAnotherName() throws Exception {
        Assumptions.assumeTrue(PostgresTestDatabase.isAvailable(),
                "PostgreSQL integration skipped: configure FLOWFORGE_DB_* variables");

        String testId = UUID.randomUUID().toString();
        String firstName = "hash-first-" + testId + ".csv";
        String secondName = "hash-second-" + testId + ".csv";
        String hash = com.flowforge.etl.cash.execution.CashInputFingerprint.sha256Hex(
                testId.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        PostgresCashStagingLoader loader =
                new PostgresCashStagingLoader(PostgresTestDatabase.dataSource());

        try {
            loader.execute(loadStep(firstName, hash), contextWithOneRecord(testId));

            var duplicate = org.junit.jupiter.api.Assertions.assertThrows(
                    com.flowforge.etl.core.execution.StepExecutionFailureException.class,
                    () -> loader.execute(loadStep(secondName, hash), contextWithOneRecord(testId)));
            assertEquals(com.flowforge.etl.core.execution.FailureClassification
                    .REQUIRES_HUMAN_INTERVENTION, duplicate.failureClassification());

            // The rejected load rolled back completely: nothing was staged under its name.
            try (Connection connection = PostgresTestDatabase.openConnection();
                 PreparedStatement statement = connection.prepareStatement(
                         "SELECT COUNT(*) FROM public.CashStaging WHERE SourceFile = ?")) {
                statement.setString(1, secondName);
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    assertEquals(0, resultSet.getInt(1));
                }
            }
        } finally {
            try (Connection connection = PostgresTestDatabase.openConnection()) {
                for (String name : List.of(firstName, secondName)) {
                    deleteBySource(connection, "public.T_MASTER_CASH", name);
                    deleteBySource(connection, "public.CashStaging", name);
                    deleteBySource(connection, "public.CashLoadControl", name);
                }
            }
        }
    }

    private static PipelineStep loadStep(String sourceFile, String contentSha256) {
        return new PipelineStep("persist-cash", "Persist", StepType.LOAD, 1,
                new StepConfiguration(Map.of(
                        "connector", "database",
                        "inputKey", "cashRecords",
                        "sourceFile", sourceFile,
                        "contentSha256", contentSha256)));
    }

    private static PipelineExecutionContext contextWithOneRecord(String testId) {
        PipelineExecutionContext context = new PipelineExecutionContext();
        context.put("cashRecords", List.of(Map.of(
                "accountCode", "HASH-" + testId.substring(0, 8),
                "adjustmentId", "ADJ-HASH",
                "currency", "EUR",
                "amount", "1.00")));
        return context;
    }

    private void deleteBySource(
            Connection connection,
            String table,
            String sourceFile) throws Exception {
        if (!List.of(
                "public.T_MASTER_CASH",
                "public.CashRejected",
                "public.CashStaging",
                "public.CashLoadControl"
        ).contains(table)) {
            throw new IllegalArgumentException("Unexpected table name");
        }

        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM " + table + " WHERE SourceFile = ?")) {
            statement.setString(1, sourceFile);
            statement.executeUpdate();
        }
    }
}
