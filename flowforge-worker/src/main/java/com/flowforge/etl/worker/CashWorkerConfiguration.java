package com.flowforge.etl.worker;

import com.flowforge.etl.application.dispatch.PipelineExecutionOutboxDispatcher;
import com.flowforge.etl.application.outbox.PipelineExecutionRequestOutbox;
import com.flowforge.etl.application.processing.LeaseProtectedPipelineExecutionRequestHandler;
import com.flowforge.etl.application.request.PipelineExecutionRequestCodec;
import com.flowforge.etl.cash.execution.CashPipelineExecutionRequestResolver;
import com.flowforge.etl.cash.execution.PipelineExecutorFactory;
import com.flowforge.etl.cash.infrastructure.postgres.PostgresCashOutputDeliveryRepository;
import com.flowforge.etl.cash.infrastructure.postgres.PostgresCashStagingLoader;
import com.flowforge.etl.core.execution.PipelineExecutor;
import com.flowforge.etl.core.repository.PipelineExecutionLeaseRepository;
import com.flowforge.etl.core.repository.PipelineExecutionRepository;
import com.flowforge.etl.infra.postgres.PostgresPipelineExecutionLeaseRepository;
import com.flowforge.etl.infra.postgres.PostgresPipelineExecutionRepository;
import com.flowforge.etl.infra.postgres.PostgresPipelineExecutionRequestOutbox;
import com.flowforge.etl.infra.rabbitmq.RabbitMqPipelineExecutionRequestConsumer;
import com.flowforge.etl.infra.rabbitmq.RabbitMqPipelineExecutionRequestPublisher;
import com.flowforge.etl.infra.rabbitmq.RabbitMqRetryPolicy;
import com.flowforge.etl.infra.rabbitmq.serialization.PipelineExecutionRequestJsonCodec;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.io.IOException;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/**
 * Wires the worker: PostgreSQL adapters on Spring's pooled data source, the Cash pipeline,
 * lease-protected request processing, the RabbitMQ consumer and the outbox dispatcher.
 *
 * <p>This is the only place that decides which adapters are used. The consumer and the
 * dispatcher each get their own channel, because RabbitMQ channels are not thread-safe.</p>
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(WorkerProperties.class)
class CashWorkerConfiguration {

    @Bean
    PipelineExecutionRequestCodec requestCodec() {
        return new PipelineExecutionRequestJsonCodec();
    }

    @Bean
    PipelineExecutionRepository executionRepository(DataSource dataSource) {
        return new PostgresPipelineExecutionRepository(dataSource);
    }

    @Bean
    PipelineExecutionLeaseRepository leaseRepository(DataSource dataSource) {
        return new PostgresPipelineExecutionLeaseRepository(dataSource);
    }

    @Bean
    PipelineExecutionRequestOutbox requestOutbox(
            DataSource dataSource, PipelineExecutionRequestCodec codec) {
        return new PostgresPipelineExecutionRequestOutbox(dataSource, codec);
    }

    @Bean
    PipelineExecutor cashPipelineExecutor(
            DataSource dataSource, PipelineExecutionRepository executionRepository) {
        return PipelineExecutorFactory.create(
                new PostgresCashOutputDeliveryRepository(dataSource),
                new PostgresCashStagingLoader(dataSource),
                null,
                executionRepository);
    }

    @Bean(destroyMethod = "shutdownNow")
    ScheduledExecutorService leaseRenewalScheduler() {
        return Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "flowforge-lease-renewal");
            thread.setDaemon(true);
            return thread;
        });
    }

    @Bean
    LeaseProtectedPipelineExecutionRequestHandler requestHandler(
            PipelineExecutor cashPipelineExecutor,
            PipelineExecutionLeaseRepository leaseRepository,
            PipelineExecutionRepository executionRepository,
            ScheduledExecutorService leaseRenewalScheduler,
            WorkerProperties properties) {
        return new LeaseProtectedPipelineExecutionRequestHandler(
                new CashPipelineExecutionRequestResolver(
                        cashPipelineExecutor, properties.uploadDir(), properties.outputDir()),
                leaseRepository,
                executionRepository,
                properties.id(),
                properties.leaseDuration(),
                properties.leaseRenewalInterval(),
                leaseRenewalScheduler);
    }

    @Bean(destroyMethod = "close")
    Connection rabbitConnection(WorkerProperties properties) throws Exception {
        ConnectionFactory factory = new ConnectionFactory();
        factory.setUri(properties.rabbitmq().uri());
        factory.setRequestedHeartbeat(30);
        return factory.newConnection(properties.id());
    }

    @Bean
    WorkerQueues workerQueues(Connection rabbitConnection, WorkerProperties properties)
            throws IOException {
        WorkerProperties.Rabbit rabbit = properties.rabbitmq();
        try (Channel channel = rabbitConnection.createChannel()) {
            Map<String, Object> queueArguments = new HashMap<>();
            if (rabbit.deadLetterExchange() != null && !rabbit.deadLetterExchange().isBlank()) {
                queueArguments.put("x-dead-letter-exchange", rabbit.deadLetterExchange().trim());
            }
            channel.queueDeclare(rabbit.queue(), true, false, false, queueArguments);

            Map<String, Object> retryArguments = new HashMap<>();
            retryArguments.put("x-message-ttl", properties.retryDelay().toMillis());
            retryArguments.put("x-dead-letter-exchange", "");
            retryArguments.put("x-dead-letter-routing-key", rabbit.queue());
            channel.queueDeclare(rabbit.retryQueue(), true, false, false, retryArguments);
            channel.queueDeclare(rabbit.deadLetterQueue(), true, false, false, Map.of());
        } catch (java.util.concurrent.TimeoutException timeout) {
            throw new IOException("Timed out closing the queue declaration channel", timeout);
        }
        return new WorkerQueues(rabbit.queue());
    }

    @Bean
    RequestConsumerLifecycle requestConsumer(
            Connection rabbitConnection,
            WorkerQueues workerQueues,
            PipelineExecutionRequestCodec codec,
            LeaseProtectedPipelineExecutionRequestHandler requestHandler,
            WorkerProperties properties) throws IOException {
        WorkerProperties.Rabbit rabbit = properties.rabbitmq();
        Channel channel = rabbitConnection.createChannel();
        channel.confirmSelect();
        DrainingRequestHandler draining = new DrainingRequestHandler(requestHandler);
        RabbitMqPipelineExecutionRequestConsumer consumer = new RabbitMqPipelineExecutionRequestConsumer(
                channel,
                codec,
                draining,
                workerQueues.requestQueue(),
                properties.prefetch(),
                new RabbitMqRetryPolicy(
                        rabbit.retryQueue(),
                        rabbit.deadLetterQueue(),
                        properties.maxRetries(),
                        properties.retryDelay().toMillis(),
                        properties.retryConfirmTimeout().toMillis()));
        return new RequestConsumerLifecycle(consumer, draining, channel);
    }

    @Bean
    @ConditionalOnProperty(name = "flowforge.worker.dispatcher.enabled", havingValue = "true",
            matchIfMissing = true)
    OutboxDispatcherLifecycle outboxDispatcher(
            Connection rabbitConnection,
            WorkerQueues workerQueues,
            PipelineExecutionRequestOutbox requestOutbox,
            PipelineExecutionRequestCodec codec,
            WorkerProperties properties) throws IOException {
        WorkerProperties.Dispatcher settings = properties.dispatcher();
        Channel channel = rabbitConnection.createChannel();
        RabbitMqPipelineExecutionRequestPublisher publisher = new RabbitMqPipelineExecutionRequestPublisher(
                channel, codec, "", workerQueues.requestQueue(),
                settings.publishConfirmTimeout().toMillis());
        PipelineExecutionOutboxDispatcher dispatcher = new PipelineExecutionOutboxDispatcher(
                requestOutbox, publisher, Clock.systemUTC(),
                properties.id(), settings.claimDuration());
        return new OutboxDispatcherLifecycle(
                dispatcher, settings.batchSize(), settings.interval(), channel);
    }

    /** Marks that the request, retry and dead-letter queues have been declared. */
    record WorkerQueues(String requestQueue) {
    }
}
