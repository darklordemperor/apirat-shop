package com.apirat.shop.catalog;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Shared by all integration tests so Spring reuses one context and one set of containers.
 */
@TestConfiguration(proxyBeanMethods = false)
class CatalogServiceTestConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));
    }

    /** Holds the pictures; the same image as in compose.yaml. */
    @Bean
    GenericContainer<?> storageContainer() {
        return new GenericContainer<>(DockerImageName.parse("chrislusf/seaweedfs:4.59"))
                .withEnv("AWS_ACCESS_KEY_ID", "test")
                .withEnv("AWS_SECRET_ACCESS_KEY", "test-secret")
                .withCommand("server", "-dir=/data", "-ip.bind=0.0.0.0", "-s3")
                .withExposedPorts(8333)
                .waitingFor(Wait.forHttp("/healthz").forPort(8333));
    }

    @Bean
    DynamicPropertyRegistrar storageProperties(GenericContainer<?> storageContainer) {
        return registry -> {
            registry.add(
                    "app.storage.endpoint",
                    () -> "http://%s:%d".formatted(storageContainer.getHost(), storageContainer.getMappedPort(8333)));
            registry.add("app.storage.access-key", () -> "test");
            registry.add("app.storage.secret-key", () -> "test-secret");
        };
    }

    @Bean
    @ServiceConnection
    KafkaContainer kafkaContainer() {
        return new KafkaContainer(DockerImageName.parse("apache/kafka:3.9.2"));
    }
}
