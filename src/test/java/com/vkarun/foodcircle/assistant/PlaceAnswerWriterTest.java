package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.ai.OllamaClient;
import com.vkarun.foodcircle.common.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// The answer = Java sentences + call 2's summary, without a real model: the client is a Mockito fake, so the test
// checks what we SEND, how the parts are joined and when call 2 is skipped. The summary's quality is checked live.
class PlaceAnswerWriterTest {

    private static final List<PlaceFacts.TopicReview> REVIEWS = List.of(
            new PlaceFacts.TopicReview(4.5, "Best biryani in town"),
            new PlaceFacts.TopicReview(3.0, "  Good biryani,\nbut we waited long  "));

    private static PlaceFacts.Branch branch(double km, List<PlaceFacts.TopicReview> reviews) {
        return new PlaceFacts.Branch("Paradise", null, km, 3.7, 4.4, 28, !reviews.isEmpty(), reviews.size(),
                List.of(), reviews);
    }

    private static PlaceFacts facts(PlaceFacts.TopicResult result, PlaceFacts.Branch nearest, PlaceFacts.Branch topic) {
        return new PlaceFacts("Paradise", "biryani", result, new PlaceFacts.Chain(1, 3.7, 28), nearest, topic,
                "straight-line distance");
    }

    private final OllamaClient client = mock(OllamaClient.class);
    private final PlaceAnswerWriter writer = new PlaceAnswerWriter(client);

    @Test
    void userMessage_hasTheTopic_thenOneReviewPerLine() {
        assertThat(PlaceAnswerWriter.userMessage("biryani", REVIEWS)).isEqualTo("""
                TOPIC: biryani
                REVIEWS:
                - Best biryani in town
                - Good biryani, but we waited long
                """);
    }

    @Test
    void reviewsToSummarise_comeFromTheBranchTheAnswerTalksAbout() {
        PlaceFacts.Branch near = branch(1.1, List.of());
        PlaceFacts.Branch other = branch(5.6, REVIEWS);

        assertThat(PlaceAnswerWriter.reviewsToSummarise(facts(PlaceFacts.TopicResult.AT_NEAREST, other, null)))
                .isEqualTo(REVIEWS);
        assertThat(PlaceAnswerWriter.reviewsToSummarise(facts(PlaceFacts.TopicResult.AT_OTHER_BRANCH, near, other)))
                .isEqualTo(REVIEWS);
        assertThat(PlaceAnswerWriter.reviewsToSummarise(facts(PlaceFacts.TopicResult.NOT_FOUND, near, null)))
                .isEmpty();
    }

    @Test
    void write_joinsTheJavaSentencesAndTheTrimmedSummary() {
        PlaceFacts facts = facts(PlaceFacts.TopicResult.AT_NEAREST, branch(1.1, REVIEWS), null);
        when(client.chat(eq(Prompts.PLACE_REVIEW_SUMMARY), anyString())).thenReturn("  Reviewers love the biryani.  \n");

        assertThat(writer.write(facts)).isEqualTo(FactSentences.write(facts) + " Reviewers love the biryani.");
    }

    @Test
    void write_withNothingToSummarise_skipsCall2() {
        PlaceFacts facts = facts(PlaceFacts.TopicResult.NOT_FOUND, branch(1.1, List.of()), null);

        assertThat(writer.write(facts)).isEqualTo(FactSentences.write(facts));
        verify(client, never()).chat(anyString(), anyString());
    }

    @Test
    void write_whenOllamaFails_isA503() {
        PlaceFacts facts = facts(PlaceFacts.TopicResult.AT_NEAREST, branch(1.1, REVIEWS), null);
        when(client.chat(anyString(), anyString())).thenThrow(new IllegalStateException("Ollama down"));

        assertThatThrownBy(() -> writer.write(facts))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
