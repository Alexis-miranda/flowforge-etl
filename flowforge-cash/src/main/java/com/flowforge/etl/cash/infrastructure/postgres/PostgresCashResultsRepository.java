package com.flowforge.etl.cash.infrastructure.postgres;

import com.flowforge.etl.cash.results.CashResultsRepository;
import com.flowforge.etl.cash.results.PersistedCashRecord;
import com.flowforge.etl.cash.results.RejectedCashRecord;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Reads retained Cash rows from PostgreSQL (primary database). */
public final class PostgresCashResultsRepository implements CashResultsRepository {

    private final DataSource dataSource;

    public PostgresCashResultsRepository(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "Data source must not be null");
    }

    @Override
    public List<PersistedCashRecord> findCashRecords(String sourceFile) {
        requireText(sourceFile, "Source file");
        String sql = """
                SELECT SourceRowNumber, AccountCode, AdjustmentId, Currency,
                       CAST(Amount AS VARCHAR(50)) AS Amount,
                       RawRecord, ProcessingStatus, RejectionReason
                FROM public.T_MASTER_CASH
                WHERE SourceFile = ?
                ORDER BY SourceRowNumber
                """;
        List<PersistedCashRecord> records = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, sourceFile);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    records.add(new PersistedCashRecord(
                            resultSet.getLong("SourceRowNumber"),
                            resultSet.getString("AccountCode"),
                            resultSet.getString("AdjustmentId"),
                            resultSet.getString("Currency"),
                            resultSet.getString("Amount"),
                            resultSet.getString("RawRecord"),
                            resultSet.getString("ProcessingStatus"),
                            resultSet.getString("RejectionReason")));
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not read persisted cash rows", exception);
        }
        return List.copyOf(records);
    }

    @Override
    public List<RejectedCashRecord> findRejectedCashRecords(String sourceFile) {
        requireText(sourceFile, "Source file");
        String sql = """
                SELECT SourceRowNumber, AccountCode, AdjustmentId, Currency,
                       CAST(Amount AS VARCHAR(50)) AS Amount,
                       RawRecord, RejectionReason
                FROM public.T_MASTER_CASH
                WHERE SourceFile = ? AND ProcessingStatus = 'REJECTED'
                ORDER BY SourceRowNumber
                """;
        List<RejectedCashRecord> records = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, sourceFile);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    records.add(new RejectedCashRecord(
                            resultSet.getLong("SourceRowNumber"),
                            resultSet.getString("AccountCode"),
                            resultSet.getString("AdjustmentId"),
                            resultSet.getString("Currency"),
                            resultSet.getString("Amount"),
                            resultSet.getString("RawRecord"),
                            resultSet.getString("RejectionReason")));
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not read rejected cash rows", exception);
        }
        return List.copyOf(records);
    }

    private static void requireText(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    fieldName + " must not be blank");
        }
    }
}
