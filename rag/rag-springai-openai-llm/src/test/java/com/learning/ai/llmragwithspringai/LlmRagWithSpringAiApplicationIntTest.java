package com.learning.ai.llmragwithspringai;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.learning.ai.llmragwithspringai.config.AbstractIntegrationTest;
import com.learning.ai.llmragwithspringai.model.request.AIChatRequest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Import(LlmRagWithSpringAiApplicationIntTest.EmbeddingConfig.class)
class LlmRagWithSpringAiApplicationIntTest extends AbstractIntegrationTest {

    private static final String UNRELATED_QUESTION = "Who won the FIFA World Cup in 2022?";

    @MockitoBean(enforceOverride = true)
    private ChatModel chatModel;

    @LocalServerPort
    private int localServerPort;

    @BeforeAll
    void setUp() {
        RestAssured.port = localServerPort;
    }

    @BeforeEach
    void setUpChatModel() {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
    }

    @ParameterizedTest
    @CsvSource({
        "What trophies did Rohit win?, Rohit won the T20 World Cup.",
        "Who is a successful IPL captain?, Rohit Sharma."
    })
    void testRag(String question, String answer) {
        Prompt prompt = askQuestion(question, answer);

        assertThat(prompt.getSystemMessage().getText()).contains("Most sixes in international cricket.");
    }

    @Test
    void testRagNoMatchingDocuments() {
        Prompt prompt = askQuestion(UNRELATED_QUESTION, "I don't know.");

        assertThat(prompt.getSystemMessage().getText().stripTrailing()).endsWith("DOCUMENTS:");
    }

    private Prompt askQuestion(String question, String answer) {
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(answer)))));

        given().contentType(ContentType.JSON)
                .body(new AIChatRequest(question))
                .when()
                .post("/api/ai/chat")
                .then()
                .statusCode(200)
                .body("response", is(answer));

        var prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(prompt.capture());
        assertThat(prompt.getValue().getUserMessage().getText()).isEqualTo(question);
        return prompt.getValue();
    }

    @Test
    void testEmptyQuery() {
        given().contentType(ContentType.JSON)
                .body(new AIChatRequest(""))
                .when()
                .post("/api/ai/chat")
                .then()
                .statusCode(400)
                .header("Content-Type", is("application/problem+json"))
                .body("detail", is("Invalid request content."))
                .body("instance", is("/api/ai/chat"))
                .body("title", is("Constraint Violation"))
                .body("violations", hasSize(1))
                .body("violations[0].field", is("question"))
                .body("violations[0].message", containsString("Query cannot be empty"))
                .log()
                .all();
    }

    @Test
    void testLongQueryString() {
        String longQuery = "a".repeat(1000); // Example of a very long query string
        given().contentType(ContentType.JSON)
                .body(new AIChatRequest(longQuery))
                .when()
                .post("/api/ai/chat")
                .then()
                .statusCode(400)
                .header("Content-Type", is("application/problem+json"))
                .body("detail", is("Invalid request content."))
                .body("instance", is("/api/ai/chat"))
                .body("title", is("Constraint Violation"))
                .body("violations", hasSize(1))
                .body("violations[0].field", is("question"))
                .body("violations[0].message", containsString("Query exceeds maximum length"))
                .log()
                .all();
    }

    @Test
    void testSpecialCharactersInQuery() {
        given().contentType(ContentType.JSON)
                .body(new AIChatRequest("@#$%^&*()"))
                .when()
                .post("/api/ai/chat")
                .then()
                .statusCode(400)
                .header("Content-Type", is("application/problem+json"))
                .body("detail", is("Invalid request content."))
                .body("instance", is("/api/ai/chat"))
                .body("title", is("Constraint Violation"))
                .body("violations", hasSize(1))
                .body("violations[0].field", is("question"))
                .body("violations[0].message", containsString("Invalid characters in query"))
                .log()
                .all();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class EmbeddingConfig {

        @Bean
        EmbeddingModel embeddingModel() {
            // The startup runner needs embeddings before JUnit setup methods run.
            return new EmbeddingModel() {
                @Override
                public EmbeddingResponse call(EmbeddingRequest request) {
                    var texts = request.getInstructions();
                    return new EmbeddingResponse(IntStream.range(0, texts.size())
                            .mapToObj(index -> new Embedding(embedText(texts.get(index)), index))
                            .toList());
                }

                @Override
                public float[] embed(Document document) {
                    return embedText(document.getText());
                }

                private float[] embedText(String text) {
                    // Opposite vectors keep the unrelated query outside pgvector's similarity threshold.
                    return new float[] {UNRELATED_QUESTION.equals(text) ? -1 : 1, 0};
                }
            };
        }
    }
}
