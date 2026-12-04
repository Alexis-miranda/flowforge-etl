package com.flowforge.etl.connectors.database;

import com.flowforge.etl.connectors.database.postgresql.PostgresPipelineExecutionLeaseRepository;
import com.flowforge.etl.connectors.database.postgresql.PostgresPipelineExecutionRepository;
import com.flowforge.etl.connectors.database.postgresql.PostgresPipelineExecutionRequestOutbox;
import com.flowforge.etl.connectors.database.sqlserver.SqlServerPipelineExecutionLeaseRepository;
import com.flowforge.etl.connectors.database.sqlserver.SqlServerPipelineExecutionRepository;
import com.flowforge.etl.connectors.database.sqlserver.SqlServerPipelineExecutionRequestOutbox;
import com.flowforge.etl.core.execution.FailureClassification;
import com.flowforge.etl.core.repository.PipelineExecutionLeaseRepository;
import com.flowforge.etl.core.repository.PipelineExecutionRepository;
import com.flowforge.etl.messaging.outbox.PipelineExecutionRequestOutbox;
import com.flowforge.etl.messaging.serialization.PipelineExecutionRequestJsonCodec;

/**
 * Composition boundary for database-specific persistence adapters.
 * Application services depend on repository contracts, never on a vendor class.
 */
public final class DatabaseAdapterFactory {
    public enum Provider { POSTGRESQL, SQLSERVER }

    private DatabaseAdapterFactory() { }

    public static Provider providerFromEnvironment() {
        String configured = System.getenv().getOrDefault("FLOWFORGE_DB_PROVIDER", "postgresql").trim();
        return switch (configured.toLowerCase(java.util.Locale.ROOT)) {
            case "postgresql", "postgres" -> Provider.POSTGRESQL;
            case "sqlserver", "mssql" -> Provider.SQLSERVER;
            default -> throw new IllegalStateException(
                    "Unsupported FLOWFORGE_DB_PROVIDER. Supported values: postgresql, sqlserver");
        };
    }

    public static boolean isConfigured() {
        return switch (providerFromEnvironment()) {
            case POSTGRESQL -> com.flowforge.etl.connectors.database.postgresql.PostgresConnectionFactory.isConfigured();
            case SQLSERVER -> com.flowforge.etl.connectors.database.sqlserver.SqlServerConnectionFactory.isConfigured();
        };
    }

    public static java.sql.Connection openConnection() throws java.sql.SQLException {
        return switch (providerFromEnvironment()) {
            case POSTGRESQL -> com.flowforge.etl.connectors.database.postgresql.PostgresConnectionFactory.openConnection();
            case SQLSERVER -> com.flowforge.etl.connectors.database.sqlserver.SqlServerConnectionFactory.openConnection();
        };
    }

    public static FailureClassification classify(java.sql.SQLException exception) {
        if (providerFromEnvironment() == Provider.SQLSERVER) {
            return com.flowforge.etl.connectors.database.sqlserver.SqlServerFailureClassifier.classify(exception);
        }
        if (exception == null) return FailureClassification.UNCLASSIFIED;
        boolean retryable = false;
        java.util.Set<java.sql.SQLException> visited =
                java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (java.sql.SQLException current = exception;
             current != null && visited.add(current);
             current = current.getNextException()) {
            String state = current.getSQLState();
            if (state != null && state.startsWith("28")) {
                return FailureClassification.REQUIRES_HUMAN_INTERVENTION;
            }
            if ("23505".equals(state)) {
                return FailureClassification.REQUIRES_HUMAN_INTERVENTION;
            }
            if (state != null && (state.startsWith("08")
                    || state.startsWith("40") || "57P01".equals(state))) {
                retryable = true;
            }
        }
        return retryable ? FailureClassification.RETRYABLE : FailureClassification.UNCLASSIFIED;
    }

    public static String schemaPrefix() {
        return providerFromEnvironment() == Provider.POSTGRESQL ? "public." : "dbo.";
    }

    public static String utcNowExpression() {
        return providerFromEnvironment() == Provider.POSTGRESQL ? "clock_timestamp()" : "SYSUTCDATETIME()";
    }

    public static PipelineExecutionRepository executionRepository() {
        return switch (providerFromEnvironment()) {
            case POSTGRESQL -> new PostgresPipelineExecutionRepository();
            case SQLSERVER -> new SqlServerPipelineExecutionRepository();
        };
    }

    public static PipelineExecutionLeaseRepository leaseRepository() {
        return switch (providerFromEnvironment()) {
            case POSTGRESQL -> new PostgresPipelineExecutionLeaseRepository();
            case SQLSERVER -> new SqlServerPipelineExecutionLeaseRepository();
        };
    }

    public static PipelineExecutionRequestOutbox requestOutbox(
            PipelineExecutionRequestJsonCodec codec) {
        return switch (providerFromEnvironment()) {
            case POSTGRESQL -> new PostgresPipelineExecutionRequestOutbox(codec);
            case SQLSERVER -> new SqlServerPipelineExecutionRequestOutbox(codec);
        };
    }
}
