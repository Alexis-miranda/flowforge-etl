package com.flowforge.etl.worker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * The FlowForge worker process: consumes execution requests from RabbitMQ and runs them,
 * and dispatches the outbox written by the API. It has no web server.
 */
@SpringBootApplication
public class FlowForgeWorkerApplication {

    public static void main(String[] args) {
        SpringApplication.run(FlowForgeWorkerApplication.class, args);
    }
}
