package com.example.ai.controller;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.ai.model.request.AIChatRequest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.apache.hc.core5.http.HttpStatus;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import reactor.core.publisher.Flux;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ChatControllerTest {

    private static final int OPENAI_EMBEDDING_DIMENSION = 1536;

    @MockitoBean(enforceOverride = true)
    private ChatModel chatModel;

    @MockitoBean(enforceOverride = true)
    private EmbeddingModel embeddingModel;

    @LocalServerPort
    private int localServerPort;

    @BeforeAll
    void setUp() {
        RestAssured.port = localServerPort;
    }

    @BeforeEach
    void setUpModelOptions() {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
    }

    @Test
    void testChat() {
        stubChat(prompt -> prompt.getUserMessage().getText().equals("Hello?"), "Hello!");

        given().contentType(ContentType.JSON)
                .body(defaultChatRequest("Hello?"))
                .when()
                .post("/api/ai/chat")
                .then()
                .statusCode(HttpStatus.SC_OK)
                .contentType(ContentType.JSON)
                .body("answer", is("Hello!"));
    }

    @Test
    void shouldReturnBadRequestForMalformedChatRequest() {
        given().contentType(ContentType.JSON)
                .body("{}") // Empty or malformed request body
                .when()
                .post("/api/ai/chat")
                .then()
                .statusCode(HttpStatus.SC_BAD_REQUEST);
    }

    @ParameterizedTest
    @MethodSource("chatPrompts")
    void shouldChatWithMultiplePrompts(String prompt) {
        String answer = "A joke about " + prompt;
        stubChat(request -> request.getUserMessage().getText().equals("Tell me a joke about " + prompt), answer);

        given().contentType(ContentType.JSON)
                .body(defaultChatRequest(prompt))
                .when()
                .post("/api/ai/chat-with-prompt")
                .then()
                .statusCode(HttpStatus.SC_OK)
                .contentType(ContentType.JSON)
                .body("answer", is(answer));
    }

    @Test
    void chatWithSystemPrompt() {
        stubChat(
                prompt -> prompt.getSystemMessage().getText().contains("sarcastic")
                        && prompt.getUserMessage().getText().equals("Tell me a joke about cricket"),
                "A cricket joke");

        given().contentType(ContentType.JSON)
                .body(defaultChatRequest("cricket"))
                .when()
                .post("/api/ai/chat-with-system-prompt")
                .then()
                .statusCode(HttpStatus.SC_OK)
                .contentType(ContentType.JSON)
                .body("answer", is("A cricket joke"));
    }

    @Test
    void shouldHandleErrorGracefullyForSystemPrompt() {
        given().contentType(ContentType.JSON)
                .body(defaultChatRequest(""))
                .when()
                .post("/api/ai/chat-with-system-prompt")
                .then()
                .statusCode(HttpStatus.SC_BAD_REQUEST);
    }

    @Test
    void shouldAnalyzeSentimentAsSarcastic() {
        String query = "Oh, fantastic! Another software update that breaks everything. Just what I needed today!";
        stubChat(
                prompt -> prompt.getInstructions().stream()
                        .anyMatch(message -> message.getText().contains(query)
                                && message.getText().contains("POSITIVE, NEGATIVE, SARCASTIC")),
                "SARCASTIC");

        given().contentType(ContentType.JSON)
                .body(defaultChatRequest(query))
                .when()
                .post("/api/ai/sentiment/analyze")
                .then()
                .statusCode(HttpStatus.SC_OK)
                .contentType(ContentType.JSON)
                .body("answer", is("SARCASTIC"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"This is a test sentence.", "Another different sentence.", "A third unique test case."})
    void shouldSerializeModelEmbedding(String input) {
        float[] embedding = new float[OPENAI_EMBEDDING_DIMENSION];
        embedding[0] = 0.5f;
        embedding[1] = -0.25f;
        when(embeddingModel.embed(input)).thenReturn(embedding);

        String response = given().contentType(ContentType.JSON)
                .body(defaultChatRequest(input))
                .when()
                .post("/api/ai/embedding-client-conversion")
                .then()
                .statusCode(HttpStatus.SC_OK)
                .contentType(ContentType.JSON)
                .extract()
                .jsonPath()
                .get("answer");

        assertThat(response).isEqualTo(Arrays.toString(embedding));
    }

    @Test
    void shouldHandleErrorCasesGracefully() {
        given().contentType(ContentType.JSON)
                .body(defaultChatRequest(""))
                .when()
                .post("/api/ai/embedding-client-conversion")
                .then()
                .statusCode(HttpStatus.SC_BAD_REQUEST);
    }

    @Test
    void outputParserWithParam() {
        stubFilmography("BalaKrishna", "Akhanda", "Simha");

        given().param("actor", "BalaKrishna")
                .when()
                .get("/api/ai/output")
                .then()
                .statusCode(HttpStatus.SC_OK)
                .contentType(ContentType.JSON)
                .body("actor", is("BalaKrishna"))
                .body("movies", contains("Akhanda", "Simha"));
    }

    @Test
    void outputParserDefaultParam() {
        stubFilmography("Jr NTR", "RRR", "Janatha Garage");

        given().when()
                .get("/api/ai/output")
                .then()
                .statusCode(HttpStatus.SC_OK)
                .contentType(ContentType.JSON)
                .body("actor", is("Jr NTR"))
                .body("movies", contains("RRR", "Janatha Garage"));
    }

    @Test
    void testRagWithSimpleStoreProvidesValidResponse() {
        String query = "Which is the restaurant with the highest grade that has a cuisine as American ?";
        stubRestaurantEmbeddings();
        when(embeddingModel.embed(query)).thenReturn(new float[] {1, -0.5f});
        stubChat(
                prompt -> {
                    String text = prompt.getUserMessage().getText();
                    return text.contains(query) && text.contains("Regina Caterers") && !text.contains("Kosher Island");
                },
                "Regina Caterers");

        given().contentType(ContentType.JSON)
                .body(defaultChatRequest(query))
                .when()
                .post("/api/ai/rag")
                .then()
                .statusCode(HttpStatus.SC_OK)
                .contentType(ContentType.JSON)
                .body("answer", is("Regina Caterers"));
    }

    @Test
    void testRagGenerateWithNoMatchingDocuments() {
        String query = "Who won the FIFA World Cup in 2022?";
        stubRestaurantEmbeddings();
        when(embeddingModel.embed(query)).thenReturn(new float[] {-1, -1});

        given().contentType(ContentType.JSON)
                .body(defaultChatRequest(query))
                .when()
                .post("/api/ai/rag")
                .then()
                .statusCode(HttpStatus.SC_OK)
                .contentType(ContentType.JSON)
                .body("answer", is("I'm sorry, I don't have enough information to answer that question."));

        verifyNoInteractions(chatModel);
    }

    /*
     * Limitation Note: Flux<String> returned in a synchronous MVC endpoint like /api/ai/chat/stream
     * may serialize as a JSON array rather than Server-Sent Events (SSE). If proper streaming is a
     * priority, the endpoint should return MediaType.TEXT_EVENT_STREAM_VALUE or the project should
     * utilize Spring WebFlux.
     */
    @Test
    void testStreamChatHappyPath() {
        when(chatModel.stream(argThat(
                        (Prompt prompt) -> prompt.getUserMessage().getText().equals("Hello!"))))
                .thenReturn(Flux.just(chatResponse("Hello!")));

        given().contentType(ContentType.JSON)
                .body(defaultChatRequest("Hello!"))
                .when()
                .post("/api/ai/chat/stream")
                .then()
                .statusCode(HttpStatus.SC_OK)
                .body(not(emptyOrNullString()));
    }

    @Test
    void testStreamChatValidationRejectsEmptyQuery() {
        given().contentType(ContentType.JSON)
                .body(defaultChatRequest(""))
                .when()
                .post("/api/ai/chat/stream")
                .then()
                .statusCode(HttpStatus.SC_BAD_REQUEST);
    }

    private void stubChat(Predicate<Prompt> matches, String answer) {
        when(chatModel.call(argThat(matches::test))).thenReturn(chatResponse(answer));
    }

    private static ChatResponse chatResponse(String answer) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(answer))));
    }

    private void stubFilmography(String actor, String firstMovie, String secondMovie) {
        stubChat(
                prompt -> prompt.getUserMessage().getText().contains("filmography for the Indian actor " + actor),
                """
                {"actor":"%s","movies":["%s","%s"]}
                """.formatted(actor, firstMovie, secondMovie));
    }

    private void stubRestaurantEmbeddings() {
        when(embeddingModel.dimensions()).thenReturn(2);
        when(embeddingModel.embed(any(Document.class))).thenAnswer(invocation -> {
            Document document = invocation.getArgument(0);
            return document.getText().contains("Regina Caterers") ? new float[] {1, 0} : new float[] {0, 1};
        });
    }

    static Stream<String> chatPrompts() {
        return Stream.of("java", "spring boot", "ai");
    }

    private AIChatRequest defaultChatRequest(String message) {
        return new AIChatRequest(message);
    }
}
