package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.ai.OllamaClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

// Assistant call 1 (D41): question text -> AssistantIntent.
// The model reads the question (Prompts.INTENT), Ollama forces the reply into our shape (IntentSchema),
// Jackson turns the JSON text into the record, and Java checks the values before anyone uses them.
// Never throws: if Ollama is down or the reply is unusable, a default intent is returned (degrade, don't fail).
@Component
public class IntentParser {

    private static final Logger log = LoggerFactory.getLogger(IntentParser.class);

    // Same upper limit as GET /api/places/nearby: above it the geohash cells grow so large the search reads most places.
    static final double MAX_RADIUS_KM = 15;
    // Used when the user gave no distance (user choice 2026-11-26: 4 km, still 5-character cells at 17.4 N).
    static final double DEFAULT_RADIUS_KM = 4;

    private final OllamaClient ollamaClient;
    private final JsonMapper jsonMapper;

    public IntentParser(OllamaClient ollamaClient, JsonMapper jsonMapper) {
        this.ollamaClient = ollamaClient;
        this.jsonMapper = jsonMapper;
    }

    public AssistantIntent understand(String question) {
        AssistantIntent raw;
        try {
            String json = ollamaClient.chatJson(Prompts.INTENT, question, "intent", IntentSchema.SCHEMA);
            raw = jsonMapper.readValue(json, AssistantIntent.class);
        } catch (RuntimeException e) {
            // Ollama down, timeout, HTTP error, empty answer or JSON we cannot read: all RuntimeExceptions.
            log.warn("assistant call 1 failed, using the default intent: {}", e.toString());
            return fallback(question);
        }
        return checked(raw, question);
    }

    // The model's values are suggestions; these rules make them safe to use. Plain Java, unit-tested without Ollama.
    static AssistantIntent checked(AssistantIntent raw, String question) {
        if (raw == null || raw.type() == null) {
            return fallback(question);
        }
        String lookingFor = isBlank(raw.lookingFor()) ? question.strip() : raw.lookingFor().strip();
        AssistantIntent.Aspect aspect = raw.aspect() == null ? AssistantIntent.Aspect.OVERALL : raw.aspect();

        // PLACE needs a name; without one we cannot look anything up, so treat it as a nearby search.
        if (raw.type() == AssistantIntent.Type.PLACE && !isBlank(raw.placeName())) {
            return new AssistantIntent(AssistantIntent.Type.PLACE, raw.placeName().strip(), null, raw.category(), lookingFor,
                    aspect);
        }
        // NEARBY: never a place name, always a usable radius.
        return new AssistantIntent(AssistantIntent.Type.NEARBY, null, radius(raw.radiusKm()), raw.category(), lookingFor,
                aspect);
    }

    // Used when call 1 gives nothing usable: search around the user with the whole question as the search text.
    static AssistantIntent fallback(String question) {
        return new AssistantIntent(AssistantIntent.Type.NEARBY, null, DEFAULT_RADIUS_KM, null, question.strip(),
                AssistantIntent.Aspect.OVERALL);
    }

    // null, zero, negative or not a number -> default; too big -> the maximum.
    private static double radius(Double radiusKm) {
        if (radiusKm == null || radiusKm.isNaN() || radiusKm <= 0) {
            return DEFAULT_RADIUS_KM;
        }
        return Math.min(radiusKm, MAX_RADIUS_KM);
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
