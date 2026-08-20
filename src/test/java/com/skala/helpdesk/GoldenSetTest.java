package com.skala.helpdesk;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.HashSet;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class GoldenSetTest {

    @Test
    void goldenSetHasSixteenCompleteUniqueCases() throws IOException {
        JsonNode cases = new ObjectMapper().readTree(
                getClass().getResourceAsStream("/golden-set.json"));
        var ids = new HashSet<String>();
        var questions = new HashSet<String>();

        assertThat(cases.isArray()).isTrue();
        assertThat(cases).hasSize(16);
        for (JsonNode testCase : cases) {
            assertThat(ids.add(testCase.path("id").asText())).isTrue();
            assertThat(questions.add(testCase.path("question").asText())).isTrue();
            assertThat(testCase.path("keywords")).isNotEmpty();
            assertThat(testCase.path("source").asText()).endsWith(".md");
        }
    }
}
