package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.ai.OllamaClient;
import com.vkarun.foodcircle.entity.PlaceCategory;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static com.vkarun.foodcircle.assistant.AssistantIntent.Aspect.AMBIENCE;
import static com.vkarun.foodcircle.assistant.AssistantIntent.Aspect.FOOD;
import static com.vkarun.foodcircle.assistant.AssistantIntent.Aspect.OVERALL;
import static com.vkarun.foodcircle.assistant.AssistantIntent.Type.NEARBY;
import static com.vkarun.foodcircle.assistant.AssistantIntent.Type.PLACE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// The checks and the fallback, without Ollama: the model's reply is typed in by hand or the client is a Mockito fake.
class IntentParserTest {

    private static final String QUESTION = "  good coffee near me  ";

    @Test
    void goodNearbyIntent_isKeptAsItIs() {
        AssistantIntent raw = new AssistantIntent(NEARBY, null, 8.0, PlaceCategory.CAFE, "coffee", FOOD);

        assertThat(IntentParser.checked(raw, QUESTION))
                .isEqualTo(new AssistantIntent(NEARBY, null, 8.0, PlaceCategory.CAFE, "coffee", FOOD));
    }

    @Test
    void radius_tooBigIsCapped_missingOrNonsenseGetsTheDefault() {
        assertThat(IntentParser.checked(new AssistantIntent(NEARBY, null, 50.0, null, "x", FOOD), QUESTION).radiusKm()).isEqualTo(15.0);
        assertThat(IntentParser.checked(new AssistantIntent(NEARBY, null, null, null, "x", FOOD), QUESTION).radiusKm()).isEqualTo(4.0);
        assertThat(IntentParser.checked(new AssistantIntent(NEARBY, null, 0.0, null, "x", FOOD), QUESTION).radiusKm()).isEqualTo(4.0);
        assertThat(IntentParser.checked(new AssistantIntent(NEARBY, null, -3.0, null, "x", FOOD), QUESTION).radiusKm()).isEqualTo(4.0);
        assertThat(IntentParser.checked(new AssistantIntent(NEARBY, null, Double.NaN, null, "x", FOOD), QUESTION).radiusKm()).isEqualTo(4.0);
    }

    @Test
    void nearby_neverKeepsAPlaceName() {
        AssistantIntent raw = new AssistantIntent(NEARBY, "coffee shops", null, null, "coffee", FOOD);

        assertThat(IntentParser.checked(raw, QUESTION).placeName()).isNull();
    }

    @Test
    void place_keepsTheNameAndDropsTheRadius() {
        AssistantIntent raw = new AssistantIntent(PLACE, " Paradise ", 5.0, null, "biryani", FOOD);

        assertThat(IntentParser.checked(raw, QUESTION))
                .isEqualTo(new AssistantIntent(PLACE, "Paradise", null, null, "biryani", FOOD));
    }

    @Test
    void placeWithoutAName_becomesANearbySearch() {
        AssistantIntent raw = new AssistantIntent(PLACE, "  ", null, null, "biryani", AMBIENCE);

        assertThat(IntentParser.checked(raw, QUESTION))
                .isEqualTo(new AssistantIntent(NEARBY, null, 4.0, null, "biryani", AMBIENCE));
    }

    @Test
    void emptyLookingFor_usesTheWholeQuestion() {
        AssistantIntent raw = new AssistantIntent(NEARBY, null, 2.0, null, " ", FOOD);

        assertThat(IntentParser.checked(raw, QUESTION).lookingFor()).isEqualTo("good coffee near me");
    }

    @Test
    void aspect_keptWhenGiven_overallWhenEmpty() {
        assertThat(IntentParser.checked(new AssistantIntent(NEARBY, null, 2.0, null, "quiet", AMBIENCE), QUESTION).aspect())
                .isEqualTo(AMBIENCE);
        assertThat(IntentParser.checked(new AssistantIntent(NEARBY, null, 2.0, null, "nice place", null), QUESTION).aspect())
                .isEqualTo(OVERALL);
        assertThat(IntentParser.checked(new AssistantIntent(PLACE, "Paradise", null, null, "x", null), QUESTION).aspect())
                .isEqualTo(OVERALL);
    }

    @Test
    void missingType_givesTheFallback() {
        assertThat(IntentParser.checked(new AssistantIntent(null, null, 2.0, null, "x", FOOD), QUESTION))
                .isEqualTo(new AssistantIntent(NEARBY, null, 4.0, null, "good coffee near me", OVERALL));
    }

    // understand() itself never throws: Ollama failing or sending unreadable JSON both give the fallback.
    @Test
    void ollamaFailing_givesTheFallback() {
        OllamaClient client = mock(OllamaClient.class);
        when(client.chatJson(anyString(), anyString(), anyString(), any())).thenThrow(new IllegalStateException("Ollama down"));

        AssistantIntent intent = new IntentParser(client, JsonMapper.builder().build()).understand(QUESTION);

        assertThat(intent).isEqualTo(new AssistantIntent(NEARBY, null, 4.0, null, "good coffee near me", OVERALL));
    }

    @Test
    void unreadableReply_givesTheFallback() {
        OllamaClient client = mock(OllamaClient.class);
        when(client.chatJson(anyString(), anyString(), anyString(), any())).thenReturn("{\"type\": \"SOMETHING_ELSE\"}");

        AssistantIntent intent = new IntentParser(client, JsonMapper.builder().build()).understand(QUESTION);

        assertThat(intent).isEqualTo(new AssistantIntent(NEARBY, null, 4.0, null, "good coffee near me", OVERALL));
    }
}
