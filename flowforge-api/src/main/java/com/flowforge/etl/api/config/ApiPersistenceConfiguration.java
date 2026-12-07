package com.flowforge.etl.api.config;

import com.flowforge.etl.application.outbox.PipelineExecutionRequestOutbox;
import com.flowforge.etl.application.pipeline.ListPipelines;
import com.flowforge.etl.application.pipeline.PipelineDescriptor;
import com.flowforge.etl.application.query.ExecutionQueryRepository;
import com.flowforge.etl.application.query.GetExecutionStatistics;
import com.flowforge.etl.application.query.SearchExecutions;
import com.flowforge.etl.application.request.PipelineExecutionRequestCodec;
import com.flowforge.etl.application.submission.SubmitExecution;
import com.flowforge.etl.cash.execution.CashPipelineDescriptor;
import com.flowforge.etl.cash.infrastructure.postgres.PostgresCashResultsRepository;
import com.flowforge.etl.cash.results.CashResultsRepository;
import com.flowforge.etl.core.repository.PipelineExecutionRepository;
import com.flowforge.etl.infra.postgres.PostgresExecutionQueryRepository;
import com.flowforge.etl.infra.postgres.PostgresPipelineExecutionRepository;
import com.flowforge.etl.infra.postgres.PostgresPipelineExecutionRequestOutbox;
import com.flowforge.etl.infra.rabbitmq.serialization.PipelineExecutionRequestJsonCodec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import com.flowforge.etl.api.execution.ExecutionQueryService;
import com.flowforge.etl.api.source.SourceRegistryService;
import com.flowforge.etl.api.system.SystemInfoService;
import com.flowforge.etl.api.upload.CsvUploadService;
import com.flowforge.etl.api.upload.LoadedFileLookup;
import com.flowforge.etl.api.user.UserAdministrationService;

/**
 * Wires the API's use cases and their PostgreSQL adapters on Spring's pooled data source.
 * Kept out of the application class so that web-slice tests, which have no data source,
 * do not load it.
 */
@Configuration(proxyBeanMethods = false)
class ApiPersistenceConfiguration {

    /**
     * A pipeline this deployment can run. Every {@link PipelineDescriptor} bean is collected
     * into the catalogue, so adding a pipeline means declaring its descriptor as a bean.
     */
    @Bean
    PipelineDescriptor cashPipeline() {
        return CashPipelineDescriptor.DESCRIPTOR;
    }

    /** The outbox payload format, shared with the worker that publishes it. */
    @Bean
    PipelineExecutionRequestCodec requestCodec() {
        return new PipelineExecutionRequestJsonCodec();
    }

    @Bean
    PipelineExecutionRequestOutbox requestOutbox(
            DataSource dataSource, PipelineExecutionRequestCodec codec) {
        return new PostgresPipelineExecutionRequestOutbox(dataSource, codec);
    }

    @Bean
    PipelineExecutionRepository executionRepository(DataSource dataSource) {
        return new PostgresPipelineExecutionRepository(dataSource);
    }

    @Bean
    ExecutionQueryRepository executionQueryRepository(
            DataSource dataSource, PipelineExecutionRequestCodec codec) {
        return new PostgresExecutionQueryRepository(dataSource, codec);
    }

    @Bean
    CashResultsRepository cashResultsRepository(DataSource dataSource) {
        return new PostgresCashResultsRepository(dataSource);
    }

    @Bean
    SearchExecutions searchExecutions(ExecutionQueryRepository repository) {
        return new SearchExecutions(repository);
    }

    @Bean
    GetExecutionStatistics executionStatistics(ExecutionQueryRepository repository) {
        return new GetExecutionStatistics(repository);
    }

    @Bean
    ListPipelines listPipelines(List<PipelineDescriptor> descriptors, ExecutionQueryRepository repository) {
        return new ListPipelines(descriptors, repository);
    }

    @Bean
    SubmitExecution submitExecution(
            PipelineExecutionRequestOutbox outbox, List<PipelineDescriptor> descriptors) {
        return new SubmitExecution(outbox, descriptors, Clock.systemUTC());
    }

    @Bean
    ExecutionQueryService executionQueryService(
            PipelineExecutionRepository repository,
            PipelineExecutionRequestOutbox outbox,
            CashResultsRepository cashResults) {
        return new ExecutionQueryService(repository, outbox, cashResults);
    }

    @Bean
    LoadedFileLookup loadedFileLookup(JdbcTemplate jdbc) {
        return contentSha256 -> jdbc.query(
                "SELECT sourcefile FROM public.cashloadcontrol WHERE contentsha256 = ?",
                (rs, row) -> rs.getString(1), contentSha256).stream().findFirst();
    }

    @Bean
    CsvUploadService csvUploadService(
            SubmitExecution submitExecution,
            SourceRegistryService sourceRegistry,
            LoadedFileLookup loadedFiles,
            @Value("${flowforge.api.upload-dir}") Path uploadDirectory,
            @Value("${flowforge.api.output-dir}") Path outputDirectory,
            @Value("${flowforge.api.back-office-code}") String backOfficeCode,
            @Value("${flowforge.api.max-upload-bytes}") int maxUploadBytes) {
        return new CsvUploadService(submitExecution, sourceRegistry, loadedFiles,
                uploadDirectory, outputDirectory, backOfficeCode, maxUploadBytes);
    }

    @Bean
    SystemInfoService systemInfoService(
            DataSource dataSource,
            ExecutionQueryRepository repository,
            ObjectProvider<BuildProperties> buildProperties,
            CsvUploadService uploads,
            @Value("${flowforge.api.back-office-code}") String backOfficeCode) {
        return new SystemInfoService(
                dataSource,
                repository,
                buildProperties.getIfAvailable(),
                new SystemInfoService.CsvUploadSettings(uploads.maxUploadBytes(), backOfficeCode));
    }

    @Bean
    UserAdministrationService userAdministrationService(JdbcTemplate jdbc, PasswordEncoder passwordEncoder) {
        return new UserAdministrationService(jdbc, passwordEncoder);
    }
}
