package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.ai.OllamaClient;
import com.vkarun.foodcircle.common.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// Call 2 without a real model: the client is a Mockito fake, so the test checks what we SEND and how we handle the
// reply or a failure. Whether the model writes a good answer is checked live, not here.
class PlaceAnswerWriterTest {

    private static final String QUESTION = "  Is Paradise's biryani good?  ";

    private static final PlaceFacts FACTS = new PlaceFacts(
            "Paradise", "biryani", PlaceFacts.TopicResult.AT_NEAREST,
            new PlaceFacts.Chain(8, 3.6, 78),
            new PlaceFacts.Branch("Paradise", null, 1.1, 3.7, 4.4, 28, true, 1,
                    List.of(new PlaceFacts.DishCount("Chicken biryani", 19, 0)),
                    List.of(new PlaceFacts.TopicReview(4.5, "Best biryani in town"))),
            null,
            "straight-line distance");

    private final OllamaClient client = mock(OllamaClient.class);
    private final PlaceAnswerWriter writer = new PlaceAnswerWriter(client, JsonMapper.builder().build());

    @Test
    void userMessage_holdsTheTrimmedQuestion_thenTheFactsAsJson() {
        String message = writer.userMessage(QUESTION, FACTS);

        assertThat(message).startsWith("QUESTION: Is Paradise's biryani good?\nFACTS: {");
        assertThat(message).contains("\"topicResult\":\"AT_NEAREST\"");
        assertThat(message).contains("{\"dish\":\"Chicken biryani\",\"liked\":19,\"disliked\":0}");
        assertThat(message).contains("\"distanceNote\":\"straight-line distance\"");
        // Null fields are left out (@JsonInclude NON_NULL): no topicBranch, no address, never the word null.
        assertThat(message).doesNotContain("topicBranch").doesNotContain("address").doesNotContain("null");
    }

    @Test
    void write_sendsTheAnswerPromptAndReturnsTheTrimmedReply() {
        when(client.chat(eq(Prompts.PLACE_ANSWER), anyString())).thenReturn("  The biryani is liked.  \n");

        assertThat(writer.write(QUESTION, FACTS)).isEqualTo("The biryani is liked.");
    }

    @Test
    void write_whenOllamaFails_isA503() {
        when(client.chat(anyString(), anyString())).thenThrow(new IllegalStateException("Ollama down"));

        assertThatThrownBy(() -> writer.write(QUESTION, FACTS))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
