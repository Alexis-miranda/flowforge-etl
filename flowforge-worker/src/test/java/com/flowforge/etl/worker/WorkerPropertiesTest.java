package com.flowforge.etl.worker;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.PropertiesPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkerPropertiesTest {

    @Test
    void shippedDefaultsBindToAValidConfiguration() throws IOException {
        StandardEnvironment environment = new StandardEnvironment();
        List<PropertySource<?>> sources = new PropertiesPropertySourceLoader()
                .load("application", new ClassPathResource("application.properties"));
        sources.forEach(environment.getPropertySources()::addLast);
        environment.getSystemProperties().put("FLOWFORGE_RABBITMQ_URI", "amqp://localhost");

        WorkerProperties properties = Binder.get(environment)
                .bind("flowforge.worker", WorkerProperties.class)
                .get();

        assertTrue(properties.id().startsWith("cash-worker-"));
        assertEquals(1, properties.prefetch());
        assertEquals(3, properties.maxRetries());
        assertEquals(Duration.ofSeconds(90), properties.leaseDuration());
        assertEquals(Duration.ofSeconds(20), properties.leaseRenewalInterval());
        assertEquals("flowforge.pipeline.requests", properties.rabbitmq().queue());
        assertEquals("flowforge.pipeline.requests.retry", properties.rabbitmq().retryQueue());
        assertEquals("flowforge.pipeline.requests.dead", properties.rabbitmq().deadLetterQueue());
        assertTrue(properties.dispatcher().enabled());
        assertEquals(Duration.ofMinutes(1), properties.dispatcher().claimDuration());
    }

    @Test
    void rejectsARenewalIntervalThatIsNotShorterThanTheLease() {
        assertThrows(IllegalArgumentException.class, () -> properties(
                Duration.ofSeconds(30), Duration.ofSeconds(30), rabbit("amqp://localhost")));
    }

    @Test
    void requiresTheRabbitMqUri() {
        assertThrows(IllegalArgumentException.class, () -> rabbit(""));
    }

    private static WorkerProperties properties(
            Duration lease, Duration renewal, WorkerProperties.Rabbit rabbit) {
        return new WorkerProperties("worker-1", 1, 3, Duration.ofSeconds(30),
                Duration.ofSeconds(5), lease, renewal, rabbit,
                new WorkerProperties.Dispatcher(true, 50, Duration.ofSeconds(1),
                        Duration.ofMinutes(1), Duration.ofSeconds(5)));
    }

    private static WorkerProperties.Rabbit rabbit(String uri) {
        return new WorkerProperties.Rabbit(uri, "requests", "requests.retry", "requests.dead", "");
    }
}
