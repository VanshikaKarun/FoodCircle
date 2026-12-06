package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.entity.PlaceCategory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// The JSON Schema of AssistantIntent, sent to Ollama in response_format so the reply must have exactly our 6 fields
// (JSON schema mode, user decision 2026-12-02; aspect added 2026-12-06). Jackson turns these maps and lists into the JSON below:
// {"type": "object",
//  "properties": {"type":       {"type": "string", "enum": ["PLACE", "NEARBY"]},
//                 "placeName":  {"type": ["string", "null"]},
//                 "radiusKm":   {"type": ["number", "null"]},
//                 "category":   {"type": ["string", "null"], "enum": ["CAFE", "RESTAURANT", "FAST_FOOD", null]},
//                 "lookingFor": {"type": "string"},
//                 "aspect":     {"type": ["string", "null"], "enum": ["FOOD", "AMBIENCE", null]}},
//  "required": ["type", "placeName", "radiusKm", "category", "lookingFor", "aspect"],
//  "additionalProperties": false}
// It fixes the SHAPE only; what the fields mean is explained in the prompt, and Java checks the values.
final class IntentSchema {

    private IntentSchema() {
    }

    static final Map<String, Object> SCHEMA = build();

    private static Map<String, Object> build() {
        // LinkedHashMap keeps insertion order; the model writes the fields in this order (type first).
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("type", Map.of("type", "string", "enum", enumNames(AssistantIntent.Type.values())));
        properties.put("placeName", Map.of("type", List.of("string", "null")));
        properties.put("radiusKm", Map.of("type", List.of("number", "null")));
        properties.put("category", Map.of("type", List.of("string", "null"), "enum", enumNamesOrNull(PlaceCategory.values())));
        properties.put("lookingFor", Map.of("type", "string"));
        // Only FOOD and AMBIENCE are offered: OVERALL is Java's default for "no aspect", not a choice for the model.
        Enum<?>[] modelAspects = {AssistantIntent.Aspect.FOOD, AssistantIntent.Aspect.AMBIENCE};
        properties.put("aspect", Map.of("type", List.of("string", "null"), "enum", enumNamesOrNull(modelAspects)));

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", List.copyOf(properties.keySet()));   // every field must be present (null allowed)
        schema.put("additionalProperties", false);                  // and no other field
        return schema;
    }

    // ["PLACE", "NEARBY"]: taken from the enum itself, so the schema can never drift from the Java code.
    private static List<String> enumNames(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).toList();
    }

    // Same plus null. The list from enumNames cannot be changed, so it is copied into a normal ArrayList first.
    private static List<String> enumNamesOrNull(Enum<?>[] values) {
        List<String> names = new ArrayList<>(enumNames(values));
        names.add(null);
        return names;
    }
}
