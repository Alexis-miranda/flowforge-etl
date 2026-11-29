package com.flowforge.etl.api;

import com.flowforge.etl.connectors.database.DatabaseAdapterFactory;
import com.flowforge.etl.core.repository.PipelineExecutionRepository;
import com.flowforge.etl.messaging.dispatch.PipelineExecutionOutboxDispatcher;
import com.flowforge.etl.messaging.outbox.PipelineExecutionRequestOutbox;
import com.flowforge.etl.messaging.rabbitmq.RabbitMqPipelineExecutionRequestPublisher;
import com.flowforge.etl.messaging.serialization.PipelineExecutionRequestJsonCodec;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.DependsOn;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@SpringBootApplication
public class FlowForgeApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(FlowForgeApiApplication.class, args);
    }

    @Bean
    PipelineExecutionRequestJsonCodec requestCodec() {
        return new PipelineExecutionRequestJsonCodec();
    }

    @Bean
    PipelineExecutionRequestOutbox requestOutbox(PipelineExecutionRequestJsonCodec codec) {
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

    @Bean
    ExecutionQueryService executionQueryService(
            PipelineExecutionRepository repository, PipelineExecutionRequestOutbox outbox) {
        return new ExecutionQueryService(repository, outbox);
    }

    @Bean(destroyMethod = "close")
    Connection rabbitConnection(@Value("${flowforge.rabbitmq.uri}") String uri) throws Exception {
        ConnectionFactory factory = new ConnectionFactory();
        factory.setUri(uri);
        factory.setRequestedHeartbeat(30);
        return factory.newConnection("flowforge-api");
    }

    @Bean(destroyMethod = "close")
    Channel rabbitChannel(
            Connection connection,
            @Value("${flowforge.rabbitmq.queue}") String queue,
            @Value("${flowforge.rabbitmq.dead-letter-exchange:}") String deadLetterExchange)
            throws Exception {
        Channel channel = connection.createChannel();
        Map<String, Object> arguments = new HashMap<>();
        if (deadLetterExchange != null && !deadLetterExchange.isBlank()) {
            arguments.put("x-dead-letter-exchange", deadLetterExchange.trim());
        }
        channel.queueDeclare(queue, true, false, false, arguments);
        return channel;
    }

    @Bean
    RabbitMqPipelineExecutionRequestPublisher requestPublisher(
            Channel channel,
            PipelineExecutionRequestJsonCodec codec,
            @Value("${flowforge.rabbitmq.queue}") String queue,
            @Value("${flowforge.api.publish-confirm-timeout-millis}") long timeout) {
        return new RabbitMqPipelineExecutionRequestPublisher(channel, codec, "", queue, timeout);
    }

    @Bean
    OutboxDispatcherLifecycle outboxDispatcherLifecycle(
            PipelineExecutionRequestOutbox outbox,
            RabbitMqPipelineExecutionRequestPublisher publisher,
            @Value("${flowforge.api.dispatch-batch-size}") int batchSize,
            @Value("${flowforge.api.dispatch-interval-millis}") long intervalMillis) {
        return new OutboxDispatcherLifecycle(outbox, publisher, batchSize, intervalMillis);
    }

    static final class OutboxDispatcherLifecycle implements AutoCloseable {
        private final PipelineExecutionOutboxDispatcher dispatcher;
        private final int batchSize;
        private final long intervalMillis;
        private ScheduledExecutorService scheduler;

        OutboxDispatcherLifecycle(PipelineExecutionRequestOutbox outbox,
                                   RabbitMqPipelineExecutionRequestPublisher publisher,
                                   int batchSize, long intervalMillis) {
            this.dispatcher = new PipelineExecutionOutboxDispatcher(
                    outbox, publisher, java.time.Clock.systemUTC());
            this.batchSize = batchSize;
            this.intervalMillis = intervalMillis;
        }

        @jakarta.annotation.PostConstruct
        void start() {
            scheduler = Executors.newSingleThreadScheduledExecutor(task -> {
                Thread thread = new Thread(task, "flowforge-outbox-dispatcher");
                thread.setDaemon(true);
                return thread;
            });
            scheduler.scheduleWithFixedDelay(() -> {
                try {
                    dispatcher.dispatchOnce(batchSize);
                } catch (RuntimeException failure) {
                    System.err.println("Outbox dispatch pass failed: " + failure.getMessage());
                }
            }, 0, intervalMillis, TimeUnit.MILLISECONDS);
        }

        @Override
        public void close() {
            if (scheduler != null) {
                scheduler.shutdown();
                try {
                    if (!scheduler.awaitTermination(10, TimeUnit.SECONDS)) {
                        scheduler.shutdownNow();
                    }
                } catch (InterruptedException interrupted) {
                    scheduler.shutdownNow();
                    Thread.currentThread().interrupt();
                }
            }
        }
    }
}