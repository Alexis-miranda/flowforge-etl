package com.flowforge.etl.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * The REST API. It records execution requests in the PostgreSQL outbox and reads execution
 * state; it does not talk to RabbitMQ. The worker dispatches the outbox and runs executions.
 */
@SpringBootApplication
public class FlowForgeApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(FlowForgeApiApplication.class, args);
    }
}
