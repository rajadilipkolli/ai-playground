package com.learning.ai.llmragwithspringai.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

class GoldenDatasetEntryTest {

    @Test
    void birthdayRequiresMonthDayAndYear() throws IOException {
        var birthday = GoldenDatasetLoader.loadGoldenDataset().stream()
                .filter(entry -> entry.question().equals("When was Rohit Sharma born?"))
                .findFirst()
                .orElseThrow();

        assertThat(birthday.matchesAnswer("April")).isFalse();
        assertThat(birthday.matchesAnswer("April 1987")).isFalse();
        assertThat(birthday.matchesAnswer("April 30")).isFalse();
        assertThat(birthday.matchesAnswer("30 1987")).isFalse();
        assertThat(birthday.matchesAnswer("30 APRIL 1987")).isTrue();
    }

    @Test
    void requiresEveryFactAndOneAlternativePerGroup() {
        var entry = new GoldenDatasetEntry(
                "Who is the captain?",
                List.of("Rohit", "Sharma"),
                List.of(List.of("captain", "skipper"), List.of("India", "national team")),
                List.of(),
                null);

        assertThat(entry.matchesAnswer("Rohit Sharma is the national team skipper."))
                .isTrue();
        assertThat(entry.matchesAnswer("Rohit Sharma is the skipper.")).isFalse();
        assertThat(entry.matchesAnswer("Rohit Sharma plays for India.")).isFalse();
        assertThat(entry.matchesAnswer("Rohit is India's captain.")).isFalse();
    }

    @Test
    void emptyAnswerRequirementsAcceptAnyResponse() {
        var entry = new GoldenDatasetEntry("Any answer", List.of(), null, List.of(), null);

        assertThat(entry.matchesAnswer("")).isTrue();
    }
}
