package com.learning.ai.llmragwithspringai.config;

import java.time.Duration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.grafana.LgtmStackContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgreSQLContainer() {
        return createPostgreSQLContainer();
    }

    @Bean
    @ServiceConnection
    LgtmStackContainer lgtmStackContainer() {
        return createLgtmStackContainer();
    }

    public static PostgreSQLContainer createPostgreSQLContainer() {
        return new PostgreSQLContainer(
                        DockerImageName.parse("pgvector/pgvector").withTag("pg19"))
                .withStartupTimeout(Duration.ofMinutes(2));
    }

    public static LgtmStackContainer createLgtmStackContainer() {
        return new LgtmStackContainer(DockerImageName.parse("grafana/otel-lgtm").withTag("0.43.0"))
                .withStartupTimeout(Duration.ofMinutes(2));
    }
}
