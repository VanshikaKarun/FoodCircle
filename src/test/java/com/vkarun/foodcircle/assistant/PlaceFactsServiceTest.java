package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.ai.OllamaClient;
import com.vkarun.foodcircle.ai.QueryEmbedder;
import com.vkarun.foodcircle.common.ApiException;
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
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

// The whole PLACE facts step against the real test database (BranchFinder, TopicSearch, rating queries all real),
// with a FAKE Ollama: the topic always gets the vector (1, 0, ...). A review vector (1, 0) is on topic (similarity 1),
// (0, 1) is off topic (similarity 0), so which branch "has biryani reviews" is decided by the test.
// The user stands at (17.40, 78.40); branches lie north of them, 0.01 degree of latitude ~ 1.1 km.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({PlaceFactsService.class, BranchFinder.class, TopicSearch.class, QueryEmbedder.class})
class PlaceFactsServiceTest {

    private static final double USER_LAT = 17.40;
    private static final double USER_LNG = 78.40;
    private static final float[] ON_TOPIC = vector768(1f, 0f);
    private static final float[] OFF_TOPIC = vector768(0f, 1f);

    @MockitoBean
    private OllamaClient ollamaClient;

    @Autowired
    private PlaceFactsService placeFactsService;

    @Autowired
    private PlaceRepository placeRepository;

    @Autowired
    private ReviewRepository reviewRepository;

    @Autowired
    private ReviewEmbeddingRepository embeddingRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    private User asha;
    private long nextOsmId = 1;

    @BeforeEach
    void setUp() {
        asha = userRepository.save(new User("asha", "Asha", "not-a-real-hash"));
        given(ollamaClient.embed(anyString())).willReturn(ON_TOPIC);
    }

    private static float[] vector768(float... first) {
        float[] vector = new float[768];
        System.arraycopy(first, 0, vector, 0, first.length);
        return vector;
    }

    private Place paradise(double latitude) {
        return placeRepository.save(
                new Place(OsmType.NODE, nextOsmId++, "Paradise", PlaceCategory.RESTAURANT, null, latitude, USER_LNG, null));
    }

    private void review(Place place, int food, int ambience, String text, float[] vector) {
        Review review = reviewRepository.save(new Review(asha, place, food, ambience, text));
        embeddingRepository.save(new ReviewEmbedding(review, AppConstants.Ollama.EMBEDDING_MODEL, vector));
    }

    private PlaceFacts build() {
        entityManager.flush();   // native SQL sees only rows already sent to the database
        return placeFactsService.build("Paradise", "biryani", USER_LAT, USER_LNG).orElseThrow();
    }

    @Test
    void unknownPlace_givesNoFacts_andOllamaIsNotCalled() {
        paradise(17.41);

        Optional<PlaceFacts> facts = placeFactsService.build("Bawarchi", "biryani", USER_LAT, USER_LNG);

        assertThat(facts).isEmpty();
        verify(ollamaClient, never()).embed(anyString());   // "not found" is answered before any model call
    }

    @Test
    void nearestBranchHasTheTopic_isAtNearest_withChainOverview() {
        Place near = paradise(17.41);    // ~1.1 km
        Place far = paradise(17.45);     // ~5.6 km
        review(near, 5, 4, "great biryani", ON_TOPIC);       // overall 4.5
        review(far, 2, 2, "slow service", OFF_TOPIC);        // overall 2.0
        review(far, 4, 4, "nice decor", OFF_TOPIC);          // overall 4.0

        PlaceFacts facts = build();

        assertThat(facts.topicResult()).isEqualTo(PlaceFacts.TopicResult.AT_NEAREST);
        assertThat(facts.nearestBranch().distanceKm()).isEqualTo(1.1);
        assertThat(facts.nearestBranch().topicReviews()).extracting(PlaceFacts.TopicReview::text)
                .containsExactly("great biryani");
        assertThat(facts.topicBranch()).isNull();
        // Chain: 2 branches, 3 reviews, (4.5 + 2.0 + 4.0) / 3 = 3.5
        assertThat(facts.chain().openBranches()).isEqualTo(2);
        assertThat(facts.chain().reviewCount()).isEqualTo(3);
        assertThat(facts.chain().rating()).isEqualTo(3.5);
        assertThat(facts.distanceNote()).isEqualTo("straight-line distance");
    }

    @Test
    void nearestBranchHasNothing_theNearestOtherBranchWithTheTopicIsReported() {
        Place near = paradise(17.41);     // ~1.1 km: reviews, but none about biryani
        paradise(17.43);                  // ~3.3 km: no reviews at all
        Place far = paradise(17.45);      // ~5.6 km: has biryani reviews
        Place farther = paradise(17.49);  // ~10 km: also has them, but `far` is nearer
        review(near, 4, 2, "slow service", OFF_TOPIC);
        review(far, 5, 5, "best biryani", ON_TOPIC);
        review(farther, 3, 3, "ok biryani", ON_TOPIC);

        PlaceFacts facts = build();

        assertThat(facts.topicResult()).isEqualTo(PlaceFacts.TopicResult.AT_OTHER_BRANCH);
        // The nearest branch is still described, with its own ratings, and says "nothing about the topic".
        assertThat(facts.nearestBranch().distanceKm()).isEqualTo(1.1);
        assertThat(facts.nearestBranch().topicFound()).isFalse();
        assertThat(facts.nearestBranch().rating()).isEqualTo(3.0);
        // The branch with the topic: the nearest one that has it (5.6 km), not the 10 km one.
        assertThat(facts.topicBranch().distanceKm()).isEqualTo(5.6);
        assertThat(facts.topicBranch().topicReviews()).extracting(PlaceFacts.TopicReview::text)
                .containsExactly("best biryani");
        assertThat(facts.chain().openBranches()).isEqualTo(4);
    }

    @Test
    void noBranchHasTheTopic_isNotFound() {
        Place near = paradise(17.41);
        Place far = paradise(17.45);
        review(near, 4, 4, "slow service", OFF_TOPIC);
        review(far, 3, 3, "nice decor", OFF_TOPIC);

        PlaceFacts facts = build();

        assertThat(facts.topicResult()).isEqualTo(PlaceFacts.TopicResult.NOT_FOUND);
        assertThat(facts.nearestBranch().topicFound()).isFalse();
        assertThat(facts.topicBranch()).isNull();
        assertThat(facts.chain().reviewCount()).isEqualTo(2);   // the general numbers are still there
    }

    @Test
    void ollamaDown_isA503() {
        paradise(17.41);
        given(ollamaClient.embed(anyString())).willThrow(new IllegalStateException("Ollama down"));
        entityManager.flush();

        assertThatThrownBy(() -> placeFactsService.build("Paradise", "biryani", USER_LAT, USER_LNG))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
