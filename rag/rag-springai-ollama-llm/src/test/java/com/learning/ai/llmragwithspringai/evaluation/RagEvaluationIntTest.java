package com.learning.ai.llmragwithspringai.evaluation;

import static org.assertj.core.api.Assertions.*;

import com.learning.ai.llmragwithspringai.config.AbstractIntegrationTest;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.Resource;

/**
 * Integration test for evaluating RAG pipeline using the golden dataset.
 * Tests retrieve documents, generate responses, and validate both response content
 * and context relevance against expected keywords.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RagEvaluationIntTest extends AbstractIntegrationTest {

    private static final Logger LOGGER = LoggerFactory.getLogger(RagEvaluationIntTest.class);

    @LocalServerPort
    private int localServerPort;

    @Autowired
    private VectorStore vectorStore;

    @Autowired
    private ChatClient.Builder chatClientBuilder;

    @Value("classpath:Rohit_Gurunath_Sharma.pdf")
    private Resource pdfResource;

    private ChatClient ragChatClient;
    private List<GoldenDatasetEntry> goldenDataset;

    @BeforeAll
    void setUp() throws IOException {
        jdbcTemplate.execute("DELETE FROM vector_store");
        dataIndexerService.loadData(pdfResource, "profile", "cricket_board", "sports");

        // Initialize the RAG-enabled ChatClient with a vector store document retriever
        var documentRetriever = VectorStoreDocumentRetriever.builder()
                .vectorStore(vectorStore)
                .similarityThreshold(0.50)
                .build();

        var queryAugmenter =
                ContextualQueryAugmenter.builder().allowEmptyContext(true).build();

        RetrievalAugmentationAdvisor retrievalAugmentationAdvisor = RetrievalAugmentationAdvisor.builder()
                .documentRetriever(documentRetriever)
                .queryAugmenter(queryAugmenter)
                .build();

        this.ragChatClient = chatClientBuilder
                .clone()
                .defaultAdvisors(retrievalAugmentationAdvisor)
                .build();

        // Load the golden dataset
        this.goldenDataset = GoldenDatasetLoader.loadGoldenDataset();

        LOGGER.info("RAG Evaluation test initialized with {} golden dataset entries", goldenDataset.size());
    }

    /**
     * Main evaluation test that iterates through the golden dataset,
     * executes the RAG pipeline, and validates responses against expected keywords.
     */
    @Test
    void testRagPipelineWithGoldenDataset() throws IOException {
        int totalEntries = goldenDataset.size();
        int passedEntries = 0;
        List<String> failures = new ArrayList<>();

        assertThat(totalEntries).as("Golden dataset should not be empty").isGreaterThan(0);

        LOGGER.info("Starting evaluation of RAG pipeline against {} golden dataset entries", totalEntries);

        for (int i = 0; i < goldenDataset.size(); i++) {
            GoldenDatasetEntry entry = goldenDataset.get(i);
            LOGGER.info("Evaluating entry {} of {}: {}", i + 1, totalEntries, entry.question());

            try {
                // Execute RAG pipeline
                ChatResponse chatResponse =
                        ragChatClient.prompt().user(entry.question()).call().chatResponse();
                String response = chatResponse.getResult().getOutput().getText();

                List<Document> retrievedDocuments =
                        chatResponse.getMetadata().get(RetrievalAugmentationAdvisor.DOCUMENT_CONTEXT);
                if (retrievedDocuments == null) {
                    retrievedDocuments = List.of();
                }
                String context = retrievedDocuments.stream()
                        .map(Document::getText)
                        .reduce((a, b) -> a + "\n" + b)
                        .orElse("");

                LOGGER.debug("Generated response: {}", response);
                LOGGER.debug("Retrieved context length: {} characters", context.length());

                // At least one expected answer keyword and context keyword must appear
                boolean answerOk = entry.expectedAnswerKeywords().isEmpty()
                        || entry.expectedAnswerKeywords().stream()
                                .anyMatch(k -> response.toLowerCase().contains(k.toLowerCase()));
                boolean contextOk = entry.expectedContextKeywords().isEmpty()
                        || entry.expectedContextKeywords().stream()
                                .anyMatch(k -> context.toLowerCase().contains(k.toLowerCase()));
                if (answerOk && contextOk) {
                    passedEntries++;
                    LOGGER.info("Entry {} evaluation PASSED", i + 1);
                } else {
                    failures.add(entry.question());
                    LOGGER.error("Entry {} evaluation FAILED", i + 1);
                }

            } catch (AssertionError e) {
                LOGGER.error("Entry {} evaluation FAILED: {}", i + 1, e.getMessage());
                throw e;
            } catch (Exception e) {
                LOGGER.error("Entry {} evaluation encountered exception: {}", i + 1, e.getMessage(), e);
                throw new AssertionError("Failed to evaluate entry " + (i + 1) + ": " + e.getMessage(), e);
            }
        }

        // Log overall results
        double passRate = (double) passedEntries / totalEntries * 100;

        LOGGER.info("=== RAG Evaluation Summary ===");
        LOGGER.info("Total Entries Evaluated: {}", totalEntries);
        LOGGER.info("Entries Passed: {} ({}%)", passedEntries, passRate);
        LOGGER.info("=============================");

        // Assert that all entries passed
        assertThat(failures)
                .as("All golden dataset entries should pass evaluation. Failed questions: " + failures)
                .isEmpty();
    }
}
