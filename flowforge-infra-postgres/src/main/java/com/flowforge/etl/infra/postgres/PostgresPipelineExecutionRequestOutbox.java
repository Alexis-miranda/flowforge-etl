package com.flowforge.etl.infra.postgres;

import com.flowforge.etl.application.outbox.PipelineExecutionOutboxMessage;
import com.flowforge.etl.application.outbox.PipelineExecutionRequestOutbox;
import com.flowforge.etl.application.request.PipelineExecutionRequest;
import com.flowforge.etl.application.request.PipelineExecutionRequestCodec;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * PostgreSQL implementation of the pipeline request outbox.
 *
 * <p>The request payload and its PENDING outbox row are committed in one
 * database transaction. RabbitMQ is deliberately not contacted here.</p>
 */
public final class PostgresPipelineExecutionRequestOutbox
        implements PipelineExecutionRequestOutbox {

    private static final String INSERT_REQUEST_SQL = """
            INSERT INTO public.ETLPipelineExecutionRequest
                (ExecutionId, PipelineType, RequestedAt, Payload)
            VALUES (?, ?, ?, ?)
            """;
    private static final String INSERT_OUTBOX_SQL = """
            INSERT INTO public.ETLOutboxMessage
                (MessageId, ExecutionId, Status, CreatedAt, PublishAttempts)
            VALUES (?, ?, 'PENDING', CURRENT_TIMESTAMP, 0)
            """;

    private final DataSource dataSource;
    private final PipelineExecutionRequestCodec codec;

    public PostgresPipelineExecutionRequestOutbox(
            DataSource dataSource, PipelineExecutionRequestCodec codec) {
        this.dataSource = Objects.requireNonNull(dataSource, "Data source must not be null");
        this.codec = Objects.requireNonNull(codec, "Codec must not be null");
    }

    @Override
    public void enqueue(PipelineExecutionRequest request) {
        Objects.requireNonNull(request, "Request must not be null");
        byte[] payload = codec.serialize(request);
        String executionId = request.executionId().toString();

        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement statement =
                             connection.prepareStatement(INSERT_REQUEST_SQL)) {
                    statement.setString(1, executionId);
                    statement.setString(2, request.pipelineType());
                    statement.setTimestamp(3, Timestamp.from(request.requestedAt()));
                    statement.setBytes(4, payload);
                    statement.executeUpdate();
                }

                try (PreparedStatement statement =
                             connection.prepareStatement(INSERT_OUTBOX_SQL)) {
                    statement.setString(1, executionId);
                    statement.setString(2, executionId);
                    statement.executeUpdate();
                }

                connection.commit();
            } catch (SQLException exception) {
                rollback(connection, exception);
                if (isDuplicateKey(exception)) {
                    verifyIdenticalExistingRequest(executionId, request);
                    return;
                }
                throw new IllegalStateException(
                        "Could not atomically enqueue pipeline execution request",
                        exception);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not open or close PostgreSQL request outbox transaction",
                    exception);
        }
    }

    private void verifyIdenticalExistingRequest(
            String executionId, PipelineExecutionRequest expectedRequest) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT Payload
                     FROM public.ETLPipelineExecutionRequest
                     WHERE ExecutionId = ?
                     """)) {
            statement.setString(1, executionId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()
                        || !expectedRequest.equals(
                                codec.deserialize(
                                        resultSet.getBytes("Payload")))) {
                    throw new IllegalStateException(
                            "Execution ID already exists with different request content: "
                                    + executionId);
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not verify an existing pipeline execution request",
                    exception);
        }
    }


    @Override
    public java.util.Optional<com.flowforge.etl.application.outbox.PipelineExecutionRequestStatus>
    findRequestStatus(UUID executionId) {
        Objects.requireNonNull(executionId, "Execution ID must not be null");
        String sql = """
                SELECT r.PipelineType, r.RequestedAt, r.Payload, o.Status,
                       o.PublishAttempts, o.LastError
                FROM public.ETLPipelineExecutionRequest r
                INNER JOIN public.ETLOutboxMessage o ON o.ExecutionId = r.ExecutionId
                WHERE r.ExecutionId = ?
                """;
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, executionId.toString());
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return java.util.Optional.empty();
                }
                return java.util.Optional.of(
                        new com.flowforge.etl.application.outbox.PipelineExecutionRequestStatus(
                                executionId,
                                resultSet.getString("PipelineType"),
                                resultSet.getString("Status"),
                                resultSet.getTimestamp("RequestedAt").toInstant(),
                                resultSet.getInt("PublishAttempts"),
                                resultSet.getString("LastError"),
                                sourceFile(resultSet.getBytes("Payload"))));
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not find pipeline execution request status", exception);
        }
    }

    @Override
    public List<com.flowforge.etl.application.outbox.PipelineExecutionRequestStatus>
    findRecentRequests(int limit) {
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException("Limit must be between 1 and 100");
        }

        String sql = """
                SELECT r.ExecutionId, r.PipelineType, r.RequestedAt, r.Payload,
                       o.Status, o.PublishAttempts, o.LastError
                FROM public.ETLPipelineExecutionRequest r
                INNER JOIN public.ETLOutboxMessage o ON o.ExecutionId = r.ExecutionId
                ORDER BY r.RequestedAt DESC, r.ExecutionId DESC
                LIMIT ?
                """;
        List<com.flowforge.etl.application.outbox.PipelineExecutionRequestStatus> requests =
                new ArrayList<>();

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, limit);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    requests.add(new com.flowforge.etl.application.outbox.PipelineExecutionRequestStatus(
                            UUID.fromString(resultSet.getString("ExecutionId")),
                            resultSet.getString("PipelineType"),
                            resultSet.getString("Status"),
                            resultSet.getTimestamp("RequestedAt").toInstant(),
                            resultSet.getInt("PublishAttempts"),
                            resultSet.getString("LastError"),
                            sourceFile(resultSet.getBytes("Payload"))));
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not find recent pipeline execution requests", exception);
        }

        return List.copyOf(requests);
    }

    private String sourceFile(byte[] payload) {
        PipelineExecutionRequest request = codec.deserialize(payload);
        String sourceFile = request.parameters().get("sourceFile");
        if (sourceFile != null && !sourceFile.isBlank()) {
            return sourceFile;
        }
        String input = request.parameters().get("input");
        if (input == null || input.isBlank()) {
            return null;
        }
        return java.nio.file.Path.of(input).getFileName().toString();
    }

    @Override
    public List<PipelineExecutionOutboxMessage> findPending(int batchSize) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("Batch size must be greater than zero");
        }

        String sql = """
                SELECT o.MessageId, o.CreatedAt, o.PublishAttempts,
                       o.LastError, r.Payload
                FROM public.ETLOutboxMessage o
                INNER JOIN public.ETLPipelineExecutionRequest r
                    ON r.ExecutionId = o.ExecutionId
                WHERE o.Status = 'PENDING'
                ORDER BY o.CreatedAt, o.MessageId
                LIMIT ?
                """;
        List<PipelineExecutionOutboxMessage> messages = new ArrayList<>();

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, batchSize);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    messages.add(new PipelineExecutionOutboxMessage(
                            UUID.fromString(resultSet.getString("MessageId")),
                            codec.deserialize(resultSet.getBytes("Payload")),
                            resultSet.getTimestamp("CreatedAt").toInstant(),
                            resultSet.getInt("PublishAttempts"),
                            resultSet.getString("LastError")));
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not read pending pipeline execution outbox messages",
                    exception);
        }
        return List.copyOf(messages);
    }

    /**
     * Claims a batch atomically: rows locked by another dispatcher's claim transaction are
     * skipped (FOR UPDATE SKIP LOCKED), and rows already claimed stay invisible until their
     * claim expires. Two dispatchers therefore never receive the same message at once.
     */
    @Override
    public List<PipelineExecutionOutboxMessage> claimPending(
            int batchSize, String claimant, java.time.Duration claimDuration) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("Batch size must be greater than zero");
        }
        if (claimant == null || claimant.isBlank()) {
            throw new IllegalArgumentException("Claimant must not be blank");
        }
        if (claimDuration == null || claimDuration.isNegative() || claimDuration.isZero()) {
            throw new IllegalArgumentException("Claim duration must be positive");
        }
        String sql = """
                WITH claimable AS (
                    SELECT MessageId
                    FROM public.ETLOutboxMessage
                    WHERE Status = 'PENDING'
                      AND (ClaimedUntil IS NULL OR ClaimedUntil < clock_timestamp())
                    ORDER BY CreatedAt, MessageId
                    LIMIT ?
                    FOR UPDATE SKIP LOCKED
                ), claimed AS (
                    UPDATE public.ETLOutboxMessage o
                    SET ClaimedBy = ?,
                        ClaimedUntil = clock_timestamp() + (? * INTERVAL '1 millisecond')
                    FROM claimable c
                    WHERE o.MessageId = c.MessageId
                    RETURNING o.MessageId, o.ExecutionId, o.CreatedAt, o.PublishAttempts, o.LastError
                )
                SELECT c.MessageId, c.CreatedAt, c.PublishAttempts, c.LastError, r.Payload
                FROM claimed c
                INNER JOIN public.ETLPipelineExecutionRequest r ON r.ExecutionId = c.ExecutionId
                ORDER BY c.CreatedAt, c.MessageId
                """;
        List<PipelineExecutionOutboxMessage> messages = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, batchSize);
            statement.setString(2, claimant);
            statement.setLong(3, claimDuration.toMillis());
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    messages.add(new PipelineExecutionOutboxMessage(
                            UUID.fromString(resultSet.getString("MessageId")),
                            codec.deserialize(resultSet.getBytes("Payload")),
                            resultSet.getTimestamp("CreatedAt").toInstant(),
                            resultSet.getInt("PublishAttempts"),
                            resultSet.getString("LastError")));
                }
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not claim pending pipeline execution outbox messages", exception);
        }
        return List.copyOf(messages);
    }

    @Override
    public boolean markPublished(UUID messageId, Instant publishedAt) {
        Objects.requireNonNull(messageId, "Message ID must not be null");
        Objects.requireNonNull(publishedAt, "Published at must not be null");
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE public.ETLOutboxMessage
                     SET Status = 'PUBLISHED', PublishedAt = ?, LastError = NULL,
                         ClaimedBy = NULL, ClaimedUntil = NULL
                     WHERE MessageId = ? AND Status = 'PENDING'
                     """)) {
            statement.setTimestamp(1, Timestamp.from(publishedAt));
            statement.setString(2, messageId.toString());
            return statement.executeUpdate() == 1;
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not mark pipeline execution outbox message as published",
                    exception);
        }
    }

    @Override
    public boolean recordPublishFailure(UUID messageId, String errorMessage) {
        Objects.requireNonNull(messageId, "Message ID must not be null");
        if (errorMessage == null || errorMessage.isBlank()) {
            throw new IllegalArgumentException("Error message must not be blank");
        }
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE public.ETLOutboxMessage
                     SET PublishAttempts = PublishAttempts + 1, LastError = ?,
                         ClaimedBy = NULL, ClaimedUntil = NULL
                     WHERE MessageId = ? AND Status = 'PENDING'
                     """)) {
            statement.setString(1, errorMessage);
            statement.setString(2, messageId.toString());
            return statement.executeUpdate() == 1;
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Could not record pipeline execution outbox publish failure",
                    exception);
        }
    }

    private static boolean isDuplicateKey(SQLException exception) {
        for (SQLException current = exception;
             current != null;
             current = current.getNextException()) {
            if ("23505".equals(current.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private static void rollback(Connection connection, SQLException cause) {
        try {
            connection.rollback();
        } catch (SQLException rollbackFailure) {
            cause.addSuppressed(rollbackFailure);
        }
    }
}
