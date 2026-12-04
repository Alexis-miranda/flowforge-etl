package com.flowforge.etl.api;

import com.flowforge.etl.application.outbox.PipelineExecutionRequestOutbox;
import com.flowforge.etl.application.request.PipelineExecutionRequestCodec;
import com.flowforge.etl.cash.infrastructure.postgres.PostgresCashResultsRepository;
import com.flowforge.etl.cash.results.CashResultsRepository;
import com.flowforge.etl.core.repository.PipelineExecutionRepository;
import com.flowforge.etl.infra.postgres.PostgresPipelineExecutionRepository;
import com.flowforge.etl.infra.postgres.PostgresPipelineExecutionRequestOutbox;
import com.flowforge.etl.infra.rabbitmq.serialization.PipelineExecutionRequestJsonCodec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.time.Clock;

/**
 * Wires the API's adapters on Spring's pooled PostgreSQL data source. Kept out of the
 * application class so that web-slice tests, which have no data source, do not load it.
 */
@Configuration(proxyBeanMethods = false)
class ApiPersistenceConfiguration {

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
    ExecutionRequestService executionRequestService(PipelineExecutionRequestOutbox outbox) {
        return new ExecutionRequestService(outbox, Clock.systemUTC());
    }

    @Bean
    CashResultsRepository cashResultsRepository(DataSource dataSource) {
        return new PostgresCashResultsRepository(dataSource);
    }

    @Bean
    ExecutionQueryService executionQueryService(
            PipelineExecutionRepository repository,
            PipelineExecutionRequestOutbox outbox,
            CashResultsRepository cashResults) {
        return new ExecutionQueryService(repository, outbox, cashResults);
    }
}
