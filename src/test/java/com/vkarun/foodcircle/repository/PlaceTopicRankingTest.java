package com.vkarun.foodcircle.repository;

import com.vkarun.foodcircle.common.AppConstants;
import com.vkarun.foodcircle.entity.OsmType;
import com.vkarun.foodcircle.entity.Place;
import com.vkarun.foodcircle.entity.PlaceCategory;
import com.vkarun.foodcircle.entity.Review;
import com.vkarun.foodcircle.entity.ReviewEmbedding;
import com.vkarun.foodcircle.entity.User;
import com.vkarun.foodcircle.repository.ReviewEmbeddingRepository.PlaceTopicScore;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;

// ReviewEmbeddingRepository.findTopPlacesForTopic against the real test database. The topic vector is (1, 0, ...);
// a review vector (1, 0) has similarity 1 (on topic), (0.8, 0.6) has 0.8 (on topic), (0.5, 0.866) about 0.5 and
// (0, 1) has 0 (both off topic with the cutoff 0.60). So which reviews count is decided by the test.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class PlaceTopicRankingTest {

    private static final float[] TOPIC = vector768(1f, 0f);
    private static final float[] ON = vector768(1f, 0f);
    private static final float[] NEAR_ON = vector768(0.8f, 0.6f);
    private static final float[] WEAK = vector768(0.5f, 0.866f);
    private static final float[] OFF = vector768(0f, 1f);
    private static final double MIN_SIMILARITY = 0.60;

    @Autowired
    private ReviewEmbeddingRepository embeddingRepository;

    @Autowired
    private ReviewRepository reviewRepository;

    @Autowired
    private PlaceRepository placeRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    private User asha;
    private long nextOsmId = 1;

    @BeforeEach
    void setUp() {
        asha = userRepository.save(new User("asha", "Asha", "not-a-real-hash"));
    }

    private static float[] vector768(float... first) {
        float[] vector = new float[768];
        System.arraycopy(first, 0, vector, 0, first.length);
        return vector;
    }

    private Place place(String name) {
        return placeRepository.save(
                new Place(OsmType.NODE, nextOsmId++, name, PlaceCategory.CAFE, null, 17.4, 78.4, null));
    }

    // food and ambience equal, so the review's overall rating is that number.
    private void review(Place place, int rating, float[] vector) {
        review(place, rating, rating, vector);
    }

    private void review(Place place, Integer food, Integer ambience, float[] vector) {
        Review review = reviewRepository.save(new Review(asha, place, food, ambience, null));
        embeddingRepository.save(new ReviewEmbedding(review, AppConstants.Ollama.EMBEDDING_MODEL, vector));
    }

    private List<PlaceTopicScore> top(List<Place> places, int limit) {
        return top(places, "OVERALL", limit);
    }

    private List<PlaceTopicScore> top(List<Place> places, String aspect, int limit) {
        entityManager.flush();   // native SQL sees only rows already sent to the database
        List<Long> ids = places.stream().map(Place::getId).toList();
        return embeddingRepository.findTopPlacesForTopic(TOPIC, AppConstants.Ollama.EMBEDDING_MODEL, ids, aspect,
                MIN_SIMILARITY, 2, limit);
    }

    @Test
    void aspectPicksTheRating_aMissingRatingFallsBackToOverall() {
        Place place = place("Great food, loud room");
        review(place, 5, 1, ON);        // overall 3.0
        review(place, 5, 1, ON);        // overall 3.0
        review(place, null, 3, ON);     // no food rating: overall 3.0 is used for FOOD

        assertThat(top(List.of(place), "FOOD", 5).get(0).getTopicRating()).isEqualTo((5 + 5 + 3) / 3.0, within(0.001));
        assertThat(top(List.of(place), "AMBIENCE", 5).get(0).getTopicRating()).isEqualTo((1 + 1 + 3) / 3.0, within(0.001));
        assertThat(top(List.of(place), "OVERALL", 5).get(0).getTopicRating()).isEqualTo(3.0, within(0.001));
    }

    @Test
    void ranksByTheRatingOfTheOnTopicReviewsOnly() {
        Place good = place("Good coffee");
        review(good, 5, ON);
        review(good, 4, NEAR_ON);
        review(good, 1, OFF);          // off topic: not counted, does not pull the topic rating down
        Place ok = place("Ok coffee");
        review(ok, 3, ON);
        review(ok, 3, ON);
        review(ok, 3, ON);

        assertThat(top(List.of(good, ok), 5))
                .extracting(PlaceTopicScore::getPlaceId, PlaceTopicScore::getTopicReviewCount,
                        PlaceTopicScore::getTopicRating)
                .containsExactly(tuple(good.getId(), 2L, 4.5), tuple(ok.getId(), 3L, 3.0));
    }

    @Test
    void placesNeedAtLeastTwoOnTopicReviews_belowTheCutoffDoesNotCount() {
        Place one = place("One coffee review");
        review(one, 5, ON);
        Place weak = place("Only weak matches");
        review(weak, 5, WEAK);
        review(weak, 5, WEAK);
        Place two = place("Two coffee reviews");
        review(two, 2, ON);
        review(two, 2, NEAR_ON);

        assertThat(top(List.of(one, weak, two), 5))
                .extracting(PlaceTopicScore::getPlaceId)
                .containsExactly(two.getId());
    }

    @Test
    void sameTopicRating_moreOnTopicReviewsFirst() {
        Place fewer = place("Fewer");
        review(fewer, 4, ON);
        review(fewer, 4, ON);
        Place more = place("More");
        review(more, 4, ON);
        review(more, 4, ON);
        review(more, 4, ON);

        assertThat(top(List.of(fewer, more), 5))
                .extracting(PlaceTopicScore::getPlaceId)
                .containsExactly(more.getId(), fewer.getId());
    }

    @Test
    void onlyTheGivenPlaces_andAtMostLimitRows() {
        Place first = place("First");
        review(first, 5, ON);
        review(first, 5, ON);
        Place second = place("Second");
        review(second, 4, ON);
        review(second, 4, ON);
        Place notAsked = place("Not in the list");
        review(notAsked, 5, ON);
        review(notAsked, 5, ON);

        assertThat(top(List.of(first, second), 1))
                .extracting(PlaceTopicScore::getPlaceId)
                .containsExactly(first.getId());
    }
}
