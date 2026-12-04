package com.flowforge.etl.infra.postgres;

import com.flowforge.etl.core.execution.PipelineExecutionLease;
import com.flowforge.etl.core.repository.PipelineExecutionLeaseRepository;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/** PostgreSQL lease adapter. The database clock and row lock arbitrate ownership. */
public final class PostgresPipelineExecutionLeaseRepository
        implements PipelineExecutionLeaseRepository {

    private final DataSource dataSource;

    public PostgresPipelineExecutionLeaseRepository(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "Data source must not be null");
    }

    @Override
    public Optional<PipelineExecutionLease> tryAcquire(
            String executionId, String ownerId, Duration leaseDuration) {
        int seconds = validateRequest(executionId, ownerId, leaseDuration);
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                int inserted;
                try (PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO public.ETLExecutionLease
                            (ExecutionId, OwnerId, LeaseUntil, FencingToken)
                        VALUES (?, ?, clock_timestamp() + (? * INTERVAL '1 second'), 1)
                        ON CONFLICT (ExecutionId) DO NOTHING
                        """)) {
                    statement.setString(1, executionId);
                    statement.setString(2, ownerId);
                    statement.setInt(3, seconds);
                    inserted = statement.executeUpdate();
                }
                if (inserted == 1) {
                    Optional<PipelineExecutionLease> lease = findOwned(connection, executionId, ownerId);
                    connection.commit();
                    return lease;
                }

                try (PreparedStatement statement = connection.prepareStatement("""
                        UPDATE public.ETLExecutionLease
                        SET OwnerId = ?,
                            LeaseUntil = clock_timestamp() + (? * INTERVAL '1 second'),
                            FencingToken = FencingToken + 1
                        WHERE ExecutionId = ? AND LeaseUntil <= clock_timestamp()
                        RETURNING ExecutionId, OwnerId, LeaseUntil, FencingToken
                        """)) {
                    statement.setString(1, ownerId);
                    statement.setInt(2, seconds);
                    statement.setString(3, executionId);
                    try (ResultSet rs = statement.executeQuery()) {
                        if (rs.next()) {
                            PipelineExecutionLease reclaimed = readLease(rs);
                            connection.commit();
                            return Optional.of(reclaimed);
                        }
                    }
                }
                connection.commit();
                return Optional.empty();
            } catch (SQLException | RuntimeException failure) {
                rollback(connection, failure);
                throw failure;
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not acquire PostgreSQL execution lease", exception);
        }
    }

    private Optional<PipelineExecutionLease> findOwned(
            Connection connection, String executionId, String ownerId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT ExecutionId, OwnerId, LeaseUntil, FencingToken
                FROM public.ETLExecutionLease
                WHERE ExecutionId = ? AND OwnerId = ?
                """)) {
            statement.setString(1, executionId);
            statement.setString(2, ownerId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(readLease(rs)) : Optional.empty();
            }
        }
    }

    @Override
    public boolean renew(PipelineExecutionLease lease, Duration duration) {
        validateLease(lease);
        int seconds = validateDuration(duration);
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE public.ETLExecutionLease
                     SET LeaseUntil = clock_timestamp() + (? * INTERVAL '1 second')
                     WHERE ExecutionId = ? AND OwnerId = ? AND FencingToken = ?
                       AND LeaseUntil > clock_timestamp()
                     """)) {
            statement.setInt(1, seconds);
            statement.setString(2, lease.executionId());
            statement.setString(3, lease.ownerId());
            statement.setLong(4, lease.fencingToken());
            return statement.executeUpdate() == 1;
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not renew PostgreSQL execution lease", exception);
        }
    }

    @Override
    public boolean release(PipelineExecutionLease lease) {
        validateLease(lease);
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE public.ETLExecutionLease
                     SET OwnerId = NULL, LeaseUntil = clock_timestamp()
                     WHERE ExecutionId = ? AND OwnerId = ? AND FencingToken = ?
                     """)) {
            statement.setString(1, lease.executionId());
            statement.setString(2, lease.ownerId());
            statement.setLong(3, lease.fencingToken());
            return statement.executeUpdate() == 1;
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not release PostgreSQL execution lease", exception);
        }
    }

    private static PipelineExecutionLease readLease(ResultSet rs) throws SQLException {
        return new PipelineExecutionLease(rs.getString("ExecutionId"), rs.getString("OwnerId"),
                rs.getTimestamp("LeaseUntil").toInstant(), rs.getLong("FencingToken"));
    }

    private static void rollback(Connection connection, Throwable failure) {
        try { connection.rollback(); } catch (SQLException rollback) { failure.addSuppressed(rollback); }
    }

    private static int validateRequest(String executionId, String ownerId, Duration duration) {
        if (executionId == null || executionId.isBlank()) throw new IllegalArgumentException("Execution ID must not be blank");
        if (ownerId == null || ownerId.isBlank()) throw new IllegalArgumentException("Lease owner ID must not be blank");
        return validateDuration(duration);
    }

    private static int validateDuration(Duration duration) {
        if (duration == null || duration.isZero() || duration.isNegative()) throw new IllegalArgumentException("Lease duration must be positive");
        long seconds = duration.getSeconds() + (duration.getNano() > 0 ? 1 : 0);
        if (seconds < 1 || seconds > Integer.MAX_VALUE) throw new IllegalArgumentException("Lease duration is out of range");
        return (int) seconds;
    }

    private static void validateLease(PipelineExecutionLease lease) {
        if (lease == null) throw new IllegalArgumentException("Lease must not be null");
    }
}
