package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.common.AppConstants;
import com.vkarun.foodcircle.entity.OsmType;
import com.vkarun.foodcircle.entity.Place;
import com.vkarun.foodcircle.entity.PlaceCategory;
import com.vkarun.foodcircle.entity.Review;
import com.vkarun.foodcircle.entity.ReviewEmbedding;
import com.vkarun.foodcircle.entity.User;
import com.vkarun.foodcircle.repository.PlaceRepository;
import com.vkarun.foodcircle.repository.ReviewEmbeddingRepository;
import com.vkarun.foodcircle.repository.ReviewRepository;
import com.vkarun.foodcircle.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

// TopicSearch against the real test database (real pgvector) with hand-made vectors instead of Ollama.
// The topic's vector is (1, 0, 0, ...). A review's similarity to it is simply its first number when its vector has
// length 1, e.g. (0.8, 0.6) -> similarity 0.8, so which reviews pass the 0.60 cutoff is known in advance.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import(TopicSearch.class)
class TopicSearchTest {

    private static final float[] TOPIC = vector768(1f, 0f);

    @Autowired
    private TopicSearch topicSearch;

    @Autowired
    private ReviewRepository reviewRepository;

    @Autowired
    private ReviewEmbeddingRepository embeddingRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PlaceRepository placeRepository;

    @Autowired
    private EntityManager entityManager;

    private User asha;
    private Place paradise;
    private long nextOsmId = 1;

    @BeforeEach
    void setUp() {
        asha = userRepository.save(new User("asha", "Asha", "not-a-real-hash"));
        paradise = place();
    }

    private Place place() {
        return placeRepository.save(
                new Place(OsmType.NODE, nextOsmId++, "Paradise", PlaceCategory.RESTAURANT, null, 17.4, 78.4, null));
    }

    // A 768-number vector (the column only accepts 768) whose first numbers we choose; the rest are 0.
    private static float[] vector768(float... first) {
        float[] vector = new float[768];
        System.arraycopy(first, 0, vector, 0, first.length);
        return vector;
    }

    // A review with ratings, text and its stored vector (saved with the app's embedding model, as the search expects).
    private Review review(Place place, int food, int ambience, String text, float[] vector) {
        Review review = reviewRepository.save(new Review(asha, place, food, ambience, text));
        embeddingRepository.save(new ReviewEmbedding(review, AppConstants.Ollama.EMBEDDING_MODEL, vector));
        return review;
    }

    @Test
    void keepsOnlyReviewsAboveTheCutoff_mostSimilarFirst_withRatingAndText() {
        review(paradise, 4, 4, "a bit about biryani", vector768(0.8f, 0.6f));      // similarity 0.8: kept, second
        review(paradise, 5, 4, "all about biryani", vector768(1f, 0f));            // similarity 1.0: kept, first
        review(paradise, 3, 3, "about the parking", vector768(0.5f, 0.866f));      // similarity 0.5: below 0.60
        entityManager.flush();

        TopicSearch.Result result = topicSearch.search(paradise.getId(), TOPIC, "biryani");

        assertThat(result.reviews()).extracting(PlaceFacts.TopicReview::text)
                .containsExactly("all about biryani", "a bit about biryani");
        assertThat(result.reviews().get(0).overallRating()).isEqualTo(4.5);        // (5 + 4) / 2, the D13 rule
    }

    @Test
    void reviewsOfOtherPlaces_areLeftOut() {
        Place otherBranch = place();
        review(otherBranch, 5, 5, "biryani at the other branch", vector768(1f, 0f));
        entityManager.flush();

        assertThat(topicSearch.search(paradise.getId(), TOPIC, "biryani").reviews()).isEmpty();
    }

    @Test
    void dishesContainingTheTopic_areCounted() {
        Review review = review(paradise, 4, 4, "about the parking", vector768(0.5f, 0.866f));   // text not on topic
        review.addDish("Chicken biryani", true);
        review.addDish("Haleem", true);                                                         // not about biryani
        entityManager.flush();

        TopicSearch.Result result = topicSearch.search(paradise.getId(), TOPIC, "biryani");

        // The dish proves the topic even though no review text was similar enough.
        assertThat(result.reviews()).isEmpty();
        assertThat(result.dishes()).containsExactly(new PlaceFacts.DishCount("Chicken biryani", 1, 0));
    }

    @Test
    void nothingAboutTheTopic_givesTwoEmptyLists() {
        Review review = review(paradise, 3, 3, "about the parking", vector768(0.5f, 0.866f));
        review.addDish("Haleem", true);
        entityManager.flush();

        TopicSearch.Result result = topicSearch.search(paradise.getId(), TOPIC, "biryani");

        assertThat(result.reviews()).isEmpty();
        assertThat(result.dishes()).isEmpty();
    }
}
