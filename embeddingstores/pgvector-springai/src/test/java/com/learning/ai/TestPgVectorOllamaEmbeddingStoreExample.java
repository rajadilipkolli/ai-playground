package com.learning.ai;

import com.learning.ai.config.ContainersConfig;
import org.springframework.boot.SpringApplication;

public class TestPgVectorOllamaEmbeddingStoreExample {

    static void main(String[] args) {
        SpringApplication.from(PgVectorOllamaEmbeddingStoreExample::main)
                .with(ContainersConfig.class)
                .run(args);
    }
}
