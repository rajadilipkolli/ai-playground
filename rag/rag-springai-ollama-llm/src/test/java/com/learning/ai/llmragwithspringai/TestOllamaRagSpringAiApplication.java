package com.learning.ai.llmragwithspringai;

import com.learning.ai.llmragwithspringai.config.TestcontainersConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.BindMode;
import org.testcontainers.ollama.OllamaContainer;
import org.testcontainers.utility.DockerImageName;

public class TestOllamaRagSpringAiApplication {

    public static void main(String[] args) {
        SpringApplication.from(OllamaRagSpringAiApplication::main)
                .with(TestcontainersConfiguration.class, LocalOllamaConfiguration.class)
                .run(args);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class LocalOllamaConfiguration {

        @Bean
        @ServiceConnection
        OllamaContainer ollama() {
            return createOllamaContainer();
        }
    }

    public static OllamaContainer createOllamaContainer() {
        return new OllamaContainer(DockerImageName.parse("ollama/ollama"))
                .withFileSystemBind(System.getProperty("user.home") + "/.ollama", "/root/.ollama", BindMode.READ_WRITE)
                .withEnv("OLLAMA_KEEP_ALIVE", "30m")
                .withEnv("OLLAMA_MAX_LOADED_MODELS", "3");
    }
}
