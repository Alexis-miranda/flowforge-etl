package com.flowforge.etl.api;

import com.flowforge.etl.cash.results.postgresql.PostgresCashResultsRepository;
import com.flowforge.etl.cash.results.CashResultsRepository;

import com.flowforge.etl.connectors.database.DatabaseAdapterFactory;
import com.flowforge.etl.core.repository.PipelineExecutionRepository;
import com.flowforge.etl.application.outbox.PipelineExecutionRequestOutbox;
import com.flowforge.etl.application.request.PipelineExecutionRequestCodec;
import com.flowforge.etl.infra.rabbitmq.serialization.PipelineExecutionRequestJsonCodec;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class FlowForgeApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(FlowForgeApiApplication.class, args);
    }

    @Bean
    PipelineExecutionRequestCodec requestCodec() {
        return new PipelineExecutionRequestJsonCodec();
    }

    @Bean
    PipelineExecutionRequestOutbox requestOutbox(PipelineExecutionRequestCodec codec) {
        return DatabaseAdapterFactory.requestOutbox(codec);
    }

    @Bean
    PipelineExecutionRepository executionRepository() {
        return DatabaseAdapterFactory.executionRepository();
    }

    @Bean
    ExecutionRequestService executionRequestService(PipelineExecutionRequestOutbox outbox) {
        return new ExecutionRequestService(outbox, java.time.Clock.systemUTC());
    }

    /** The API runs on PostgreSQL only (its DataSource and Flyway migrations are PostgreSQL). */
    @Bean
    CashResultsRepository cashResultsRepository() {
        return new PostgresCashResultsRepository();
    }

    @Bean
    ExecutionQueryService executionQueryService(
            PipelineExecutionRepository repository,
            PipelineExecutionRequestOutbox outbox,
            CashResultsRepository cashResults) {
        return new ExecutionQueryService(repository, outbox, cashResults);
    }
}
