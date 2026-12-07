package com.learning.ai.llmragwithspringai.evaluation;

import java.util.List;
import java.util.Locale;

/**
 * Represents a single entry in the golden evaluation dataset.
 * Each entry contains a question and expected keywords for answer and context validation.
 */
public record GoldenDatasetEntry(
        String question,
        List<String> expectedAnswerKeywords,
        List<List<String>> expectedAnswerSynonymGroups,
        List<String> expectedContextKeywords,
        String groundTruthAnswer) {

    public GoldenDatasetEntry {
        expectedAnswerSynonymGroups = expectedAnswerSynonymGroups == null ? List.of() : expectedAnswerSynonymGroups;
    }

    boolean matchesAnswer(String response) {
        String normalizedResponse = response.toLowerCase(Locale.ROOT);
        return expectedAnswerKeywords.stream()
                        .allMatch(keyword -> normalizedResponse.contains(keyword.toLowerCase(Locale.ROOT)))
                && expectedAnswerSynonymGroups.stream()
                        .allMatch(group -> group.stream()
                                .anyMatch(keyword -> normalizedResponse.contains(keyword.toLowerCase(Locale.ROOT))));
    }
}
