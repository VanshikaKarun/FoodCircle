package com.vkarun.foodcircle.assistant;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

// Plain unit test: checks the JSON Jackson makes from the schema maps (the same conversion RestClient does).
class IntentSchemaTest {

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void schema_becomesTheExpectedJson() {
        JsonNode actual = mapper.valueToTree(IntentSchema.SCHEMA);
        JsonNode expected = mapper.readTree("""
                {"type": "object",
                 "properties": {"type":       {"type": "string", "enum": ["PLACE", "NEARBY"]},
                                "placeName":  {"type": ["string", "null"]},
                                "radiusKm":   {"type": ["number", "null"]},
                                "category":   {"type": ["string", "null"], "enum": ["CAFE", "RESTAURANT", "FAST_FOOD", null]},
                                "lookingFor": {"type": "string"},
                                "aspect":     {"type": ["string", "null"], "enum": ["FOOD", "AMBIENCE", null]}},
                 "required": ["type", "placeName", "radiusKm", "category", "lookingFor", "aspect"],
                 "additionalProperties": false}""");

        // Compares content, not text: the order of keys inside an object does not matter
        // (Map.of gives no fixed order), while the order inside lists ("enum", "required") does.
        assertThat(actual).isEqualTo(expected);
    }
}
