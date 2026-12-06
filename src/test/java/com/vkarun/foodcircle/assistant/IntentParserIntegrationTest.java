package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.ai.OllamaClient;
import com.vkarun.foodcircle.common.AppConstants;
import com.vkarun.foodcircle.entity.PlaceCategory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

// Call 1 against the REAL Ollama (skipped when it is off). The three questions that went wrong on 2026-12-02 with a
// one-line prompt. They are NOT the examples in Prompts.INTENT, so a pass means the model understood, not copied.
class IntentParserIntegrationTest {

    private static IntentParser parser;

    @BeforeAll
    static void requireRunningOllama() {
        assumeTrue(ollamaIsRunning(), "Ollama is not running on " + AppConstants.Ollama.BASE_URL + ", skipping");
        parser = new IntentParser(new OllamaClient(), JsonMapper.builder().build());
    }

    @Test
    void nearbyQuestionWithDistanceAndCategory() {
        AssistantIntent intent = parser.understand("best coffee places near me within 8 km");
        System.out.println("coffee 8 km -> " + intent);

        assertThat(intent.type()).isEqualTo(AssistantIntent.Type.NEARBY);
        assertThat(intent.placeName()).isNull();
        assertThat(intent.radiusKm()).isEqualTo(8.0);
        assertThat(intent.category()).isEqualTo(PlaceCategory.CAFE);
        // No check on aspect here: with the same prompt the model gave FOOD 3 times, then AMBIENCE 6 times
        // (2026-12-06). The user accepted that call 1's aspect is sometimes wrong for this question.
    }

    @Test
    void questionAboutOneNamedPlace() {
        AssistantIntent intent = parser.understand("Is the biryani at Paradise good?");
        System.out.println("Paradise biryani -> " + intent);

        assertThat(intent.type()).isEqualTo(AssistantIntent.Type.PLACE);
        assertThat(intent.placeName()).containsIgnoringCase("paradise");
        assertThat(intent.radiusKm()).isNull();
        assertThat(intent.lookingFor()).containsIgnoringCase("biryani");
        assertThat(intent.aspect()).isEqualTo(AssistantIntent.Aspect.FOOD);
    }

    @Test
    void nearbyQuestionWithoutDistance() {
        AssistantIntent intent = parser.understand("somewhere quiet to eat");
        System.out.println("quiet to eat -> " + intent);

        assertThat(intent.type()).isEqualTo(AssistantIntent.Type.NEARBY);
        assertThat(intent.placeName()).isNull();
        assertThat(intent.radiusKm()).isEqualTo(IntentParser.DEFAULT_RADIUS_KM);   // no distance given -> the default
        assertThat(intent.aspect()).isEqualTo(AssistantIntent.Aspect.AMBIENCE);
    }

    private static boolean ollamaIsRunning() {
        try (HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build()) {
            HttpRequest request = HttpRequest.newBuilder(URI.create(AppConstants.Ollama.BASE_URL + "/api/version"))
                    .timeout(Duration.ofSeconds(1))
                    .GET()
                    .build();
            return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
        } catch (Exception e) {
            return false;
        }
    }
}
