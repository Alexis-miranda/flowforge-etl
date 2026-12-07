package com.flowforge.etl.api.system;

import com.flowforge.etl.application.query.ExecutionQueryRepository;
import com.flowforge.etl.application.query.ProcessingBacklog;
import org.springframework.boot.info.BuildProperties;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;

/**
 * Read-only facts about this installation, for the settings page. Nothing secret is
 * returned: no URLs with credentials, no passwords, no environment dump.
 *
 * <p>The API does not connect to RabbitMQ, so it cannot report the broker directly. The
 * outbox backlog stands in for it: if requests stay pending, no worker is dispatching or
 * the broker is unreachable.</p>
 */
public class SystemInfoService {

    private final DataSource dataSource;
    private final ExecutionQueryRepository executions;
    private final BuildProperties build;
    private final CsvUploadSettings uploads;

    public SystemInfoService(DataSource dataSource, ExecutionQueryRepository executions,
                             BuildProperties build, CsvUploadSettings uploads) {
        this.dataSource = dataSource;
        this.executions = executions;
        this.build = build;
        this.uploads = uploads;
    }

    public SystemInfo info() {
        Database database = database();
        ProcessingBacklog backlog = database.available() ? executions.backlog() : null;
        return new SystemInfo(
                build == null ? "unknown" : build.getVersion(),
                build == null ? null : build.getTime(),
                database,
                backlog,
                backlog == null || backlog.oldestPendingRequestAt() == null
                        ? null
                        : Duration.between(backlog.oldestPendingRequestAt(), Instant.now()).toSeconds(),
                uploads);
    }

    private Database database() {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metadata = connection.getMetaData();
            return new Database(true, metadata.getDatabaseProductName(),
                    metadata.getDatabaseProductVersion());
        } catch (SQLException unavailable) {
            return new Database(false, null, null);
        }
    }

    public record SystemInfo(
            String version,
            Instant builtAt,
            Database database,
            ProcessingBacklog backlog,
            Long oldestPendingRequestAgeSeconds,
            CsvUploadSettings uploads) {
    }

    public record Database(boolean available, String product, String version) {
    }

    public record CsvUploadSettings(long maxBytes, String defaultBackOfficeCode) {
    }
}
