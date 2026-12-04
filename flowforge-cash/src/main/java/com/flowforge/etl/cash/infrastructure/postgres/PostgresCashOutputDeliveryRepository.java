package com.flowforge.etl.cash.infrastructure.postgres;

import com.flowforge.etl.cash.delivery.CashOutputDelivery;
import com.flowforge.etl.cash.delivery.CashOutputDeliveryRepository;
import com.flowforge.etl.core.execution.PipelineExecutionLease;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Cash output delivery state stored in PostgreSQL. */
public final class PostgresCashOutputDeliveryRepository implements CashOutputDeliveryRepository {

    private final DataSource dataSource;

    public PostgresCashOutputDeliveryRepository(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "Data source must not be null");
    }

    private String table() { return "public.CashOutputDelivery"; }
    private String leases() { return "public.ETLExecutionLease"; }
    private String now() { return "clock_timestamp()"; }

    @Override
    public List<String> findPendingSources() {
        String sql = "SELECT SourceFile FROM " + table()
                + " WHERE DeliveryStatus = 'PENDING' ORDER BY CreatedAt, SourceFile";
        List<String> sources = new ArrayList<>();
        try (Connection c = dataSource.getConnection();
             PreparedStatement s = c.prepareStatement(sql);
             ResultSet r = s.executeQuery()) {
            while (r.next()) sources.add(r.getString("SourceFile"));
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read pending output deliveries", e);
        }
        return List.copyOf(sources);
    }

    @Override
    public CashOutputDelivery findBySourceFile(String sourceFile) {
        String sql = "SELECT OutputDirectory, OutputFileName, CsvPayload, PayloadSha256, "
                + "DeliveryStatus, PublishedPath, PublishedSha256, PublishedExecutionId "
                + "FROM " + table() + " WHERE SourceFile = ?";
        try (Connection c = dataSource.getConnection();
             PreparedStatement s = c.prepareStatement(sql)) {
            s.setString(1, sourceFile);
            try (ResultSet r = s.executeQuery()) {
                if (!r.next()) return null;
                return new CashOutputDelivery(r.getString("OutputDirectory"),
                        r.getString("OutputFileName"), r.getBytes("CsvPayload"),
                        r.getString("PayloadSha256"), r.getString("DeliveryStatus"),
                        r.getString("PublishedPath"), r.getString("PublishedSha256"),
                        r.getString("PublishedExecutionId"));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read output delivery", e);
        }
    }

    @Override
    public void markPublished(String sourceFile) {
        String sql = "UPDATE " + table() + " SET DeliveryStatus = 'PUBLISHED', "
                + "PublishedAt = " + now() + ", LastError = NULL "
                + "WHERE SourceFile = ? AND DeliveryStatus = 'PENDING'";
        try (Connection c = dataSource.getConnection();
             PreparedStatement s = c.prepareStatement(sql)) {
            s.setString(1, sourceFile);
            if (s.executeUpdate() != 1) {
                throw new IllegalStateException("Delivery was not pending when publication completed: " + sourceFile);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("File was published but delivery status could not be updated", e);
        }
    }

    @Override
    public boolean markPublished(String sourceFile, String executionId,
                                 String publishedPath, String publishedSha256) {
        validateArtifact(executionId, publishedPath, publishedSha256);
        String sql = "UPDATE " + table() + " SET DeliveryStatus = 'PUBLISHED', "
                + "PublishedAt = " + now() + ", LastError = NULL, PublishedPath = ?, "
                + "PublishedSha256 = ?, PublishedExecutionId = ? "
                + "WHERE SourceFile = ? AND DeliveryStatus = 'PENDING'";
        try (Connection c = dataSource.getConnection();
             PreparedStatement s = c.prepareStatement(sql)) {
            bindArtifact(s, publishedPath, publishedSha256, executionId, sourceFile);
            return s.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new IllegalStateException("Artifact was written but delivery reference could not be updated", e);
        }
    }

    @Override
    public boolean markPublished(String sourceFile, PipelineExecutionLease lease) {
        validateLease(lease);
        String sql = "UPDATE " + table() + " SET DeliveryStatus = 'PUBLISHED', "
                + "PublishedAt = " + now() + ", LastError = NULL "
                + "WHERE SourceFile = ? AND DeliveryStatus = 'PENDING' AND EXISTS "
                + "(SELECT 1 FROM " + leases() + " l WHERE l.ExecutionId = ? "
                + "AND l.OwnerId = ? AND l.FencingToken = ? AND l.LeaseUntil > " + now() + ")";
        try (Connection c = dataSource.getConnection();
             PreparedStatement s = c.prepareStatement(sql)) {
            s.setString(1, sourceFile);
            bindLease(s, lease, 1);
            return s.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new IllegalStateException("Fenced delivery status update failed", e);
        }
    }

    @Override
    public boolean markPublished(String sourceFile, PipelineExecutionLease lease,
                                 String publishedPath, String publishedSha256) {
        validateLease(lease);
        validateArtifact(lease.executionId(), publishedPath, publishedSha256);
        String sql = "UPDATE " + table() + " SET DeliveryStatus = 'PUBLISHED', "
                + "PublishedAt = " + now() + ", LastError = NULL, PublishedPath = ?, "
                + "PublishedSha256 = ?, PublishedExecutionId = ? "
                + "WHERE SourceFile = ? AND DeliveryStatus = 'PENDING' AND EXISTS "
                + "(SELECT 1 FROM " + leases() + " l WHERE l.ExecutionId = ? "
                + "AND l.OwnerId = ? AND l.FencingToken = ? AND l.LeaseUntil > " + now() + ")";
        try (Connection c = dataSource.getConnection();
             PreparedStatement s = c.prepareStatement(sql)) {
            s.setString(1, publishedPath);
            s.setString(2, publishedSha256);
            s.setString(3, lease.executionId());
            s.setString(4, sourceFile);
            bindLease(s, lease, 4);
            return s.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new IllegalStateException("Fenced delivery artifact update failed", e);
        }
    }

    @Override
    public void recordError(String sourceFile, String message) {
        String sql = "UPDATE " + table() + " SET LastError = ? "
                + "WHERE SourceFile = ? AND DeliveryStatus = 'PENDING'";
        try (Connection c = dataSource.getConnection();
             PreparedStatement s = c.prepareStatement(sql)) {
            s.setString(1, safeMessage(message));
            s.setString(2, sourceFile);
            s.executeUpdate();
        } catch (SQLException e) {
            System.err.println("Could not record delivery error: " + e.getMessage());
        }
    }

    @Override
    public boolean recordError(String sourceFile, String message, PipelineExecutionLease lease) {
        validateLease(lease);
        String sql = "UPDATE " + table() + " SET LastError = ? "
                + "WHERE SourceFile = ? AND DeliveryStatus = 'PENDING' AND EXISTS "
                + "(SELECT 1 FROM " + leases() + " l WHERE l.ExecutionId = ? "
                + "AND l.OwnerId = ? AND l.FencingToken = ? AND l.LeaseUntil > " + now() + ")";
        try (Connection c = dataSource.getConnection();
             PreparedStatement s = c.prepareStatement(sql)) {
            s.setString(1, safeMessage(message));
            s.setString(2, sourceFile);
            bindLease(s, lease, 2);
            return s.executeUpdate() == 1;
        } catch (SQLException e) {
            System.err.println("Could not record fenced delivery error: " + e.getMessage());
            return false;
        }
    }

    private static void bindArtifact(PreparedStatement s, String path, String hash,
                                     String executionId, String sourceFile) throws SQLException {
        s.setString(1, path); s.setString(2, hash); s.setString(3, executionId); s.setString(4, sourceFile);
    }
    private static void bindLease(PreparedStatement s, PipelineExecutionLease lease, int offset) throws SQLException {
        s.setString(1 + offset, lease.executionId());
        s.setString(2 + offset, lease.ownerId());
        s.setLong(3 + offset, lease.fencingToken());
    }
    private static void validateArtifact(String executionId, String path, String hash) {
        if (executionId == null || executionId.isBlank() || path == null || path.isBlank()
                || hash == null || !hash.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Published artifact metadata is invalid");
        }
    }
    private static void validateLease(PipelineExecutionLease lease) {
        if (lease == null) throw new IllegalArgumentException("Execution lease must not be null");
    }
    private static String safeMessage(String message) {
        String value = message == null ? "Unknown publication error" : message;
        return value.length() > 1000 ? value.substring(0, 1000) : value;
    }
}
