package com.flowforge.etl.infra.postgres;

import com.flowforge.etl.core.execution.FailureClassification;

import java.sql.SQLException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Maps PostgreSQL SQLSTATE codes to the engine's failure classification. */
public final class PostgresFailureClassifier {

    private PostgresFailureClassifier() {
    }

    public static FailureClassification classify(SQLException exception) {
        if (exception == null) {
            return FailureClassification.UNCLASSIFIED;
        }
        boolean retryable = false;
        Set<SQLException> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        for (SQLException current = exception;
             current != null && visited.add(current);
             current = current.getNextException()) {
            String state = current.getSQLState();
            // 28xxx: invalid authorization; 23505: unique violation (a duplicate load).
            if (state != null && state.startsWith("28") || "23505".equals(state)) {
                return FailureClassification.REQUIRES_HUMAN_INTERVENTION;
            }
            // 08xxx: connection; 40xxx: rollback (serialization, deadlock); 57P01: admin shutdown.
            if (state != null && (state.startsWith("08")
                    || state.startsWith("40") || "57P01".equals(state))) {
                retryable = true;
            }
        }
        return retryable ? FailureClassification.RETRYABLE : FailureClassification.UNCLASSIFIED;
    }
}
