package com.vkarun.foodcircle.assistant;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// Plain unit test: hand-made facts in, the exact answer text out.
class NearbySentencesTest {

    private static NearbyFacts facts(double radiusKm, int placesInRadius, List<NearbyFacts.NearbyPlace> places) {
        return new NearbyFacts("coffee", AssistantIntent.Aspect.FOOD, radiusKm, null, placesInRadius, places);
    }

    @Test
    void rankedPlaces_introThenOneNumberedLineEach() {
        List<NearbyFacts.NearbyPlace> places = List.of(
                new NearbyFacts.NearbyPlace("Good Brew", null, 2.2, 3.0, 3, 5.0, 2,
                        List.of(new PlaceFacts.DishCount("Filter coffee", 1, 0))),
                new NearbyFacts.NearbyPlace("Ok Beans", null, 1.1, 3.0, 2, 3.0, 2, List.of()));

        assertThat(NearbySentences.write(facts(4.0, 2, places))).isEqualTo("""
                Within 4 km (straight-line distance), these places have the best reviews for coffee:
                1. Good Brew, about 2.2 km away, coffee rated 5.0 out of 5 in 2 reviews (3.0 overall from 3 reviews); \
                Filter coffee liked 1 time, disliked 0 times.
                2. Ok Beans, about 1.1 km away, coffee rated 3.0 out of 5 in 2 reviews (3.0 overall from 2 reviews).""");
    }

    @Test
    void placesButNoneWithEnoughTopicReviews() {
        assertThat(NearbySentences.write(facts(4.0, 403, List.of()))).isEqualTo(
                "I looked at 403 places within 4 km (straight-line distance), but none has at least 2 reviews about coffee.");
    }

    @Test
    void noPlacesInTheCircle_andAFractionalRadiusIsKept() {
        assertThat(NearbySentences.write(facts(0.5, 0, List.of()))).isEqualTo(
                "I found no open places within 0.5 km (straight-line distance).");
    }
}
