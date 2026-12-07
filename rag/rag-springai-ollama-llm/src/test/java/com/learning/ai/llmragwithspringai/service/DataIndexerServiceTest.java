package com.learning.ai.llmragwithspringai.service;

import static com.learning.ai.llmragwithspringai.util.TestResourceUtil.createMockResource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.learning.ai.llmragwithspringai.config.properties.RagIngestionProperties;
import com.learning.ai.llmragwithspringai.model.response.IngestionResult;
import com.learning.ai.llmragwithspringai.model.response.IngestionStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class DataIndexerServiceTest {

    @Mock
    private TokenTextSplitter tokenTextSplitter;

    @Mock
    private VectorStore vectorStore;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private MeterRegistry meterRegistry;

    @Mock
    private Timer timer;

    @Mock
    private Counter counter;

    @Mock
    private RagIngestionProperties ragIngestionProperties;

    @Mock
    private ChatClient.Builder chatClientBuilder;

    @Mock
    private ChatClient chatClient;

    @Mock
    private TransactionTemplate transactionTemplate;

    private DataIndexerService dataIndexerService;

    @BeforeEach
    void setUp() {
        lenient().when(meterRegistry.timer(anyString())).thenReturn(timer);
        lenient().when(meterRegistry.counter(anyString())).thenReturn(counter);

        chatClient = mock(ChatClient.class, Mockito.RETURNS_DEEP_STUBS);
        lenient().when(chatClientBuilder.build()).thenReturn(chatClient);
        RagIngestionProperties.Pdf pdfProps = new RagIngestionProperties.Pdf();
        pdfProps.setTopPagesToSkip(0);
        lenient().when(ragIngestionProperties.getPdf()).thenReturn(pdfProps);

        lenient()
                .doAnswer(invocation -> {
                    Consumer<TransactionStatus> callback = invocation.getArgument(0);
                    callback.accept(null);
                    return null;
                })
                .when(transactionTemplate)
                .executeWithoutResult(ArgumentMatchers.any());

        dataIndexerService = new DataIndexerService(
                tokenTextSplitter,
                vectorStore,
                meterRegistry,
                jdbcTemplate,
                chatClientBuilder,
                transactionTemplate,
                ragIngestionProperties,
                false,
                "llava");
    }

    @Test
    void testSkipDuplicateContentSameFilename() {
        Resource resource = createMockResource("test.txt", "Some content");

        Document existingDoc = new Document("doc-123", "existing-content", Collections.emptyMap());

        // First JdbcTemplate query is for content_hash
        when(jdbcTemplate.queryForList(anyString(), eq(String.class), anyString()))
                .thenReturn(List.of("doc-123"));

        IngestionResult result = dataIndexerService.loadData(resource, null, null, null);

        assertThat(result.status()).isEqualTo(IngestionStatus.SKIPPED_DUPLICATE);
        assertThat(result.filename()).isEqualTo("test.txt");
        assertThat(result.chunksIngested()).isEqualTo(0);
        assertThat(result.chunksDeleted()).isEqualTo(0);

        verify(vectorStore, never()).accept(anyList());
        verify(vectorStore, never()).delete(anyList());
    }

    @Test
    void testReplaceChangedContentSameFilename() {
        Resource resource = createMockResource("test.txt", "New modified content");

        Document oldDoc = new Document("doc-123", "old-content", Collections.emptyMap());

        Document newDoc = new Document("New modified content");
        when(tokenTextSplitter.apply(anyList())).thenReturn(List.of(newDoc));

        // First query (hash) -> empty
        // Second query (filename) -> returns old document
        when(jdbcTemplate.queryForList(anyString(), eq(String.class), anyString()))
                .thenReturn(Collections.emptyList())
                .thenReturn(List.of("doc-123"));

        IngestionResult result = dataIndexerService.loadData(resource, null, null, null);

        assertThat(result.status()).isEqualTo(IngestionStatus.REPLACED);
        assertThat(result.filename()).isEqualTo("test.txt");
        assertThat(result.chunksIngested()).isEqualTo(1);
        assertThat(result.chunksDeleted()).isEqualTo(1);

        verify(vectorStore).delete(List.of("doc-123"));
        verify(vectorStore).accept(anyList());
    }

    @Test
    void testSkipDuplicateContentDifferentFilename() {
        Resource resource = createMockResource("new-file.txt", "Identical content");

        Document existingDoc = new Document("doc-999", "Identical content", Collections.emptyMap());

        // First query (hash) -> returns existing document
        when(jdbcTemplate.queryForList(anyString(), eq(String.class), anyString()))
                .thenReturn(List.of("doc-999"));

        IngestionResult result = dataIndexerService.loadData(resource, null, null, null);

        assertThat(result.status()).isEqualTo(IngestionStatus.SKIPPED_DUPLICATE);
        assertThat(result.filename()).isEqualTo("new-file.txt");
        assertThat(result.chunksIngested()).isEqualTo(0);
        assertThat(result.chunksDeleted()).isEqualTo(0);

        verify(vectorStore, never()).delete(anyList());
        verify(vectorStore, never()).accept(anyList());
    }

    @Test
    void testIngestNewFile() {
        Resource resource = createMockResource("brand-new.txt", "Fresh content");

        Document newDoc = new Document("Fresh content");
        when(tokenTextSplitter.apply(anyList())).thenReturn(List.of(newDoc));

        // First query (hash) -> empty
        // Second query (filename) -> empty
        lenient()
                .when(jdbcTemplate.queryForList(anyString(), eq(String.class), any(), any(), any(), any()))
                .thenReturn(Collections.emptyList());
        lenient()
                .when(jdbcTemplate.queryForList(anyString(), eq(String.class), anyString()))
                .thenReturn(Collections.emptyList());

        IngestionResult result = dataIndexerService.loadData(resource, "POLICY", "HR", "EmployeeBenefits");

        assertThat(result.status()).isEqualTo(IngestionStatus.INGESTED);
        assertThat(result.filename()).isEqualTo("brand-new.txt");
        assertThat(result.chunksIngested()).isEqualTo(1);
        assertThat(result.chunksDeleted()).isEqualTo(0);

        verify(vectorStore, never()).delete(anyList());

        ArgumentCaptor<List<Document>> captor = ArgumentCaptor.forClass(List.class);
        verify(vectorStore).accept(captor.capture());

        List<Document> ingestedDocs = captor.getValue();
        assertThat(ingestedDocs).hasSize(1);
        assertThat(ingestedDocs.getFirst().getMetadata()).containsEntry("documentType", "POLICY");
        assertThat(ingestedDocs.getFirst().getMetadata()).containsEntry("owner", "HR");
        assertThat(ingestedDocs.getFirst().getMetadata()).containsEntry("category", "EmployeeBenefits");
    }

    @Test
    void testPdfIngestionWithVisionEnabled() {
        DataIndexerService visionService = new DataIndexerService(
                tokenTextSplitter,
                vectorStore,
                meterRegistry,
                jdbcTemplate,
                chatClientBuilder,
                transactionTemplate,
                ragIngestionProperties,
                true,
                "llava");

        Resource resource = new FileSystemResource("src/test/resources/minimal-vision.pdf");

        // First query (hash) -> empty
        // Second query (filename) -> empty
        lenient()
                .when(jdbcTemplate.queryForList(anyString(), eq(String.class), any(), any(), any(), any()))
                .thenReturn(Collections.emptyList());
        lenient()
                .when(jdbcTemplate.queryForList(anyString(), eq(String.class), anyString()))
                .thenReturn(Collections.emptyList());

        lenient().when(tokenTextSplitter.apply(anyList())).thenAnswer(inv -> inv.getArgument(0));

        // stub chat client to return expected description
        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        lenient()
                .when(chatClient.prompt(promptCaptor.capture()).call().content())
                .thenReturn("Described image content");

        IngestionResult result = visionService.loadData(resource, null, null, null);

        ArgumentCaptor<List> captor = ArgumentCaptor.forClass(List.class);
        verify(vectorStore).accept(captor.capture());
        List ingested = captor.getValue();
        assertThat(ingested).isNotEmpty();
        Document ingestedDoc = (Document) ingested.getFirst();
        assertThat(ingestedDoc.getText()).contains("Described image content");
        assertThat(ingestedDoc.getText()).contains("Vision Model Test Document");
        assertThat(ingestedDoc.getText()).contains("Here is a pie chart");
        assertThat(ingestedDoc.getText()).contains("Language");
        assertThat(ingestedDoc.getText()).contains("Java");
        assertThat(result.status()).isEqualTo(IngestionStatus.INGESTED);

        Prompt capturedPrompt = promptCaptor.getValue();
        assertThat(capturedPrompt.getOptions()).isInstanceOf(OllamaChatOptions.class);
        OllamaChatOptions opts = (OllamaChatOptions) capturedPrompt.getOptions();
        assertThat(opts.getModel()).isEqualTo("llava");
        assertThat(((UserMessage) capturedPrompt.getInstructions().getFirst()).getMedia())
                .isNotEmpty();
    }

    @Test
    void testPdfIngestionWithVisionImageLimitExceeded() {
        RagIngestionProperties.Pdf pdfProperties = mock(RagIngestionProperties.Pdf.class);
        when(pdfProperties.getMaxImagesPerPdf()).thenReturn(2);
        when(pdfProperties.getMaxPdfSizeBytes()).thenReturn(10L * 1024 * 1024);
        when(pdfProperties.getMaxPixelsPerImage()).thenReturn(5000000L);
        when(ragIngestionProperties.getPdf()).thenReturn(pdfProperties);

        Resource resource = new FileSystemResource("src/test/resources/multi-vision.pdf");

        lenient()
                .when(jdbcTemplate.queryForList(anyString(), eq(String.class), any(), any(), any(), any()))
                .thenReturn(Collections.emptyList());
        lenient()
                .when(jdbcTemplate.queryForList(anyString(), eq(String.class), anyString()))
                .thenReturn(Collections.emptyList());

        ChatClient.ChatClientRequestSpec requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
        lenient().when(chatClientBuilder.build()).thenReturn(chatClient);
        lenient().when(chatClient.prompt(any(Prompt.class))).thenReturn(requestSpec);

        ChatResponse mockResponse =
                new ChatResponse(List.of(new Generation(new AssistantMessage("Described image content"))));
        ChatClient.CallResponseSpec callResponseSpec = mock(ChatClient.CallResponseSpec.class);
        lenient().when(requestSpec.call()).thenReturn(callResponseSpec);
        lenient().when(callResponseSpec.chatResponse()).thenReturn(mockResponse);

        DataIndexerService visionService = new DataIndexerService(
                tokenTextSplitter,
                vectorStore,
                meterRegistry,
                jdbcTemplate,
                chatClientBuilder,
                transactionTemplate,
                ragIngestionProperties,
                true,
                "llava");

        IngestionResult result = visionService.loadData(resource, null, null, null);

        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatClient, times(2)).prompt(promptCaptor.capture()); // Limit is 2

        assertThat(result.status()).isEqualTo(IngestionStatus.INGESTED);
    }
}
