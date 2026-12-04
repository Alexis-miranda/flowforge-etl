package com.flowforge.etl.worker;

import com.flowforge.etl.infra.rabbitmq.RabbitMqPipelineExecutionRequestConsumer;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Starts consuming once the application context is ready and, on shutdown, cancels new
 * deliveries and waits for in-flight requests before Spring closes the lease scheduler
 * and the RabbitMQ connection.
 */
final class RequestConsumerLifecycle implements SmartLifecycle {

    private static final Logger LOG = LoggerFactory.getLogger(RequestConsumerLifecycle.class);

    private final RabbitMqPipelineExecutionRequestConsumer consumer;
    private final DrainingRequestHandler handler;
    private final Channel channel;
    private volatile boolean running;

    RequestConsumerLifecycle(
            RabbitMqPipelineExecutionRequestConsumer consumer,
            DrainingRequestHandler handler,
            Channel channel) {
        this.consumer = consumer;
        this.handler = handler;
        this.channel = channel;
    }

    @Override
    public void start() {
        try {
            consumer.start();
            running = true;
            LOG.info("Consuming pipeline execution requests");
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not start the RabbitMQ consumer", failure);
        }
    }

    @Override
    public void stop() {
        try {
            consumer.close();
        } catch (IOException failure) {
            LOG.warn("Could not cancel the RabbitMQ consumer: {}", failure.getMessage());
        }
        handler.awaitIdle();
        try {
            channel.close();
        } catch (Exception failure) {
            LOG.warn("Could not close the consumer channel: {}", failure.getMessage());
        }
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
