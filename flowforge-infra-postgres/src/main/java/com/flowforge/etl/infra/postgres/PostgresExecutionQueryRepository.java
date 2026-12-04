package com.flowforge.etl.infra.postgres;

import com.flowforge.etl.application.query.ExecutionQueryRepository;
import com.flowforge.etl.application.query.ExecutionSearchCriteria;
import com.flowforge.etl.application.query.ExecutionStatistics;
import com.flowforge.etl.application.query.ExecutionSummary;
import com.flowforge.etl.application.query.Page;
import com.flowforge.etl.application.query.ProcessingBacklog;
import com.flowforge.etl.application.request.PipelineExecutionRequest;
import com.flowforge.etl.application.request.PipelineExecutionRequestCodec;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Execution history read model: every accepted request, joined with its execution once a
 * worker has started it. Requests not started yet report QUEUED (still in the outbox) or
 * DISPATCHED (published to the broker).
 */
public final class PostgresExecutionQueryRepository implements ExecutionQueryRepository {

    // One definition of the derived status, shared by search, count and statistics.
    private static final String RUNS = """
            WITH runs AS (
                SELECT r.ExecutionId, r.PipelineType, r.RequestedAt, r.Payload,
                       COALESCE(e.Status,
                                CASE WHEN o.Status = 'PENDING' THEN 'QUEUED' ELSE 'DISPATCHED' END)
                           AS Status,
                       e.PipelineId, e.FailedStepId,
                       COALESCE(e.ErrorMessage, o.LastError) AS ErrorMessage,
                       e.StartedAt, e.FinishedAt,
                       COALESCE(e.TotalRecords, 0) AS TotalRecords,
                       COALESCE(e.ValidRecords, 0) AS ValidRecords,
                       COALESCE(e.RejectedRecords, 0) AS RejectedRecords
                FROM public.ETLPipelineExecutionRequest r
                INNER JOIN public.ETLOutboxMessage o ON o.ExecutionId = r.ExecutionId
                LEFT JOIN public.ETLExecution e ON e.ExecutionId = r.ExecutionId
            )
            """;

    private static final String FILTER = """
            WHERE (CAST(? AS VARCHAR) IS NULL OR Status = ?)
              AND (CAST(? AS VARCHAR) IS NULL OR PipelineType = ?)
              AND (CAST(? AS TIMESTAMPTZ) IS NULL OR RequestedAt >= ?)
              AND (CAST(? AS TIMESTAMPTZ) IS NULL OR RequestedAt < ?)
            """;

    private final DataSource dataSource;
    private final PipelineExecutionRequestCodec codec;

    public PostgresExecutionQueryRepository(DataSource dataSource, PipelineExecutionRequestCodec codec) {
        this.dataSource = Objects.requireNonNull(dataSource, "Data source must not be null");
        this.codec = Objects.requireNonNull(codec, "Codec must not be null");
    }

    @Override
    public Page<ExecutionSummary> search(ExecutionSearchCriteria criteria) {
        String select = RUNS + "SELECT * FROM runs " + FILTER
                + "ORDER BY RequestedAt DESC, ExecutionId DESC LIMIT ? OFFSET ?";
        String count = RUNS + "SELECT COUNT(*) FROM runs " + FILTER;
        try (Connection connection = dataSource.getConnection()) {
            long total;
            try (PreparedStatement statement = connection.prepareStatement(count)) {
                bindFilter(statement, criteria.status(), criteria.pipelineType(),
                        criteria.from(), criteria.to());
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    total = resultSet.getLong(1);
                }
            }
            List<ExecutionSummary> items = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(select)) {
                int next = bindFilter(statement, criteria.status(), criteria.pipelineType(),
                        criteria.from(), criteria.to());
                statement.setInt(next++, criteria.size());
                statement.setLong(next, criteria.offset());
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        items.add(summary(resultSet));
                    }
                }
            }
            return new Page<>(items, criteria.page(), criteria.size(), total);
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not search executions", exception);
        }
    }

    @Override
    public ExecutionStatistics statistics(Instant from, Instant to) {
        String sql = RUNS + """
                SELECT Status, PipelineType, COUNT(*) AS Executions,
                       SUM(TotalRecords) AS TotalRecords,
                       SUM(ValidRecords) AS ValidRecords,
                       SUM(RejectedRecords) AS RejectedRecords
                FROM runs
                """ + FILTER + "GROUP BY Status, PipelineType";
        Map<String, Long> byStatus = new LinkedHashMap<>();
        Map<String, Long> byPipeline = new LinkedHashMap<>();
        long executions = 0;
        long total = 0;
        long valid = 0;
        long rejected = 0;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bindFilter(statement, null, null, from, to);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    long count = resultSet.getLong("Executions");
                    byStatus.merge(resultSet.getString("Status"), count, Long::sum);
                    byPipeline.merge(resultSet.getString("PipelineType"), count, Long::sum);
                    executions += count;
                    total += resultSet.getLong("TotalRecords");
                    valid += resultSet.getLong("ValidRecords");
                    rejected += resultSet.getLong("RejectedRecords");
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not compute execution statistics", exception);
        }
        double rejectionRate = total == 0 ? 0.0 : (double) rejected / total;
        return new ExecutionStatistics(from, to, executions, byStatus, byPipeline,
                total, valid, rejected, rejectionRate);
    }

    @Override
    public ProcessingBacklog backlog() {
        String sql = """
                SELECT (SELECT COUNT(*) FROM public.ETLOutboxMessage WHERE Status = 'PENDING')
                           AS PendingRequests,
                       (SELECT MIN(CreatedAt) FROM public.ETLOutboxMessage WHERE Status = 'PENDING')
                           AS OldestPending,
                       (SELECT COUNT(*) FROM public.ETLExecution WHERE Status = 'RUNNING')
                           AS RunningExecutions
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {
            resultSet.next();
            return new ProcessingBacklog(
                    resultSet.getLong("PendingRequests"),
                    instant(resultSet, "OldestPending"),
                    resultSet.getLong("RunningExecutions"));
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not read the processing backlog", exception);
        }
    }

    private static int bindFilter(PreparedStatement statement, String status, String pipelineType,
                                  Instant from, Instant to) throws SQLException {
        int index = 1;
        for (String value : new String[] {status, pipelineType}) {
            statement.setString(index++, value);
            statement.setString(index++, value);
        }
        for (Instant value : new Instant[] {from, to}) {
            if (value == null) {
                statement.setNull(index++, Types.TIMESTAMP_WITH_TIMEZONE);
                statement.setNull(index++, Types.TIMESTAMP_WITH_TIMEZONE);
            } else {
                statement.setTimestamp(index++, Timestamp.from(value));
                statement.setTimestamp(index++, Timestamp.from(value));
            }
        }
        return index;
    }

    private ExecutionSummary summary(ResultSet resultSet) throws SQLException {
        return new ExecutionSummary(
                resultSet.getString("ExecutionId"),
                resultSet.getString("PipelineType"),
                resultSet.getString("PipelineId"),
                resultSet.getString("Status"),
                resultSet.getString("FailedStepId"),
                resultSet.getString("ErrorMessage"),
                instant(resultSet, "RequestedAt"),
                instant(resultSet, "StartedAt"),
                instant(resultSet, "FinishedAt"),
                sourceFile(resultSet.getBytes("Payload")),
                resultSet.getInt("TotalRecords"),
                resultSet.getInt("ValidRecords"),
                resultSet.getInt("RejectedRecords"));
    }

    private String sourceFile(byte[] payload) {
        PipelineExecutionRequest request = codec.deserialize(payload);
        String sourceFile = request.parameters().get("sourceFile");
        if (sourceFile != null && !sourceFile.isBlank()) {
            return sourceFile;
        }
        String input = request.parameters().get("input");
        return input == null || input.isBlank() ? null : Path.of(input).getFileName().toString();
    }

    private static Instant instant(ResultSet resultSet, String column) throws SQLException {
        Timestamp value = resultSet.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
