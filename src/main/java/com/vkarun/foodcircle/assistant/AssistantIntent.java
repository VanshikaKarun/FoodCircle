package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.entity.PlaceCategory;

// What assistant call 1 understood from the question (D41; fields decided by the user 2026-12-02).
// The model fills it as JSON that must match our schema; Java checks the values before using any of them.
// Example: "best coffee places near me within 8 km" -> {type NEARBY, placeName null, radiusKm 8, category CAFE,
//          lookingFor "coffee", aspect FOOD}
public record AssistantIntent(
        // Which path Java takes: one named place, or a search around the user.
        Type type,
        // PLACE only: the place the user named ("Paradise"). Null for NEARBY.
        String placeName,
        // NEARBY only: size of the search circle. Null = the user gave none (Java uses the default).
        Double radiusKm,
        // Kind of place, if the user said one ("cafe"). Null = all kinds.
        PlaceCategory category,
        // What the user is looking for, in their words ("quiet place to work"): the text for the semantic search.
        String lookingFor,
        // Which rating fits the topic, used to rank NEARBY places (user decision 2026-12-06). The model may only
        // choose FOOD or AMBIENCE (IntentSchema); when it leaves the field empty, IntentParser sets OVERALL.
        Aspect aspect) {

    public enum Type {
        PLACE,    // a question about one named place: "Is Paradise's biryani good?"
        NEARBY    // places around the user: "good coffee near me"
    }

    public enum Aspect {
        FOOD,       // a dish, a drink, "good food": rank by the food rating
        AMBIENCE,   // quiet, cosy, good for work, family dinner: rank by the ambience rating
        OVERALL     // Java's default when the model gives no aspect: the D13 overall rating
    }
}
