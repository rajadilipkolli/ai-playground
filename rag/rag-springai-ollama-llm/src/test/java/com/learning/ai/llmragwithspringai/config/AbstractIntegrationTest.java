package com.learning.ai.llmragwithspringai.config;

import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

import com.learning.ai.llmragwithspringai.TestOllamaRagSpringAiApplication;
import com.learning.ai.llmragwithspringai.service.AIChatService;
import com.learning.ai.llmragwithspringai.service.DataIndexerService;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.grafana.LgtmStackContainer;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.ollama.OllamaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
        webEnvironment = RANDOM_PORT,
        properties = {"spring.ai.ollama.init.timeout=15m", "spring.ai.ollama.chat.num-predict=256"})
public abstract class AbstractIntegrationTest {

    @ServiceConnection
    protected static final OllamaContainer OLLAMA_CONTAINER = TestOllamaRagSpringAiApplication.createOllamaContainer();

    @ServiceConnection
    protected static final PostgreSQLContainer POSTGRES_CONTAINER =
            TestcontainersConfiguration.createPostgreSQLContainer();

    @ServiceConnection
    protected static final LgtmStackContainer LGTM_CONTAINER = TestcontainersConfiguration.createLgtmStackContainer();

    static {
        Startables.deepStart(OLLAMA_CONTAINER, POSTGRES_CONTAINER, LGTM_CONTAINER)
                .join();
    }

    @Autowired
    protected ChatClient.Builder chatClientBuilder;

    @Autowired
    protected AIChatService aiChatService;

    @Autowired
    protected DataIndexerService dataIndexerService;

    @Autowired
    protected JsonMapper jsonMapper;

    @Autowired
    protected JdbcTemplate jdbcTemplate;
}
