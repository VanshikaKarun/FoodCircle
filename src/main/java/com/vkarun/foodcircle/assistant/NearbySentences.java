package com.vkarun.foodcircle.assistant;

import java.util.ArrayList;
import java.util.List;

// The whole NEARBY answer, written by Java (no call 2 on this path, user decision 2026-12-06): an intro line, then one
// numbered line per place, best first. Wording agreed with the user the same day. Plain Java, unit-tested.
final class NearbySentences {

    private NearbySentences() {
    }

    static String write(NearbyFacts facts) {
        String within = "within " + km(facts.radiusKm()) + " km (straight-line distance)";
        String topic = facts.lookingFor();

        if (facts.placesInRadius() == 0) {
            return "I found no open places " + within + ".";
        }
        if (facts.places().isEmpty()) {
            return "I looked at " + facts.placesInRadius() + " places " + within
                    + ", but none has at least " + NearbyFactsService.MIN_TOPIC_REVIEWS + " reviews about " + topic + ".";
        }

        List<String> lines = new ArrayList<>();
        lines.add("Within " + km(facts.radiusKm()) + " km (straight-line distance), these places have the best reviews for "
                + topic + ":");
        int number = 1;
        for (NearbyFacts.NearbyPlace place : facts.places()) {
            lines.add(number + ". " + line(place, topic));
            number++;
        }
        return String.join("\n", lines);
    }

    // "Good Brew, about 2.2 km away, coffee rated 5.0 out of 5 in 2 reviews (3.0 overall from 3 reviews);
    //  Filter coffee liked 1 time, disliked 0 times."
    private static String line(NearbyFacts.NearbyPlace place, String topic) {
        String text = place.name() + ", about " + place.distanceKm() + " km away, "
                + topic + " rated " + place.topicRating() + " out of 5 in " + count(place.topicReviewCount(), "review")
                + " (" + place.rating() + " overall from " + count(place.reviewCount(), "review") + ")";
        for (PlaceFacts.DishCount dish : place.topicDishes()) {
            text += "; " + dish.dish() + " liked " + count(dish.liked(), "time")
                    + ", disliked " + count(dish.disliked(), "time");
        }
        return text + ".";
    }

    // 4.0 -> "4", 2.5 -> "2.5": a radius the user typed as "4 km" should not come back as "4.0 km".
    private static String km(double value) {
        return value == Math.floor(value) ? String.valueOf((long) value) : String.valueOf(value);
    }

    // 1 -> "1 review", 3 -> "3 reviews".
    private static String count(int n, String word) {
        return n + " " + word + (n == 1 ? "" : "s");
    }
}
