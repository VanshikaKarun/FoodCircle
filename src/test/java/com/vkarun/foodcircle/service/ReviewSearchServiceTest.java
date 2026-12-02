package com.vkarun.foodcircle.service;

import com.vkarun.foodcircle.ai.OllamaClient;
import com.vkarun.foodcircle.common.ApiException;
import com.vkarun.foodcircle.common.AppConstants;
import com.vkarun.foodcircle.dto.ReviewSearchResult;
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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

// The search service against the real test database (real pgvector query) with a FAKE Ollama: the test decides
// which vector the question gets, so the right order of the results is known in advance.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import(ReviewSearchService.class)
class ReviewSearchServiceTest {

    @MockitoBean
    private OllamaClient ollamaClient;

    @Autowired
    private ReviewSearchService searchService;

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

    private Review coffee;
    private Review tea;
    private Review biryani;

    @BeforeEach
    void setUp() {
        User asha = userRepository.save(new User("asha", "Asha", "not-a-real-hash"));
        Place cafe = placeRepository.save(new Place(OsmType.NODE, 1L, "Cafe One", PlaceCategory.CAFE, null, 17.4, 78.4, null));

        coffee = reviewWithVector(new Review(asha, cafe, 5, 4, "great filter coffee"), 1f, 0f);
        coffee.addDish("Filter coffee", true);
        tea = reviewWithVector(new Review(asha, cafe, 4, 4, "nice masala tea"), 0.8f, 0.6f);
        biryani = reviewWithVector(new Review(asha, cafe, 3, null, "spicy biryani"), 0f, 1f);

        entityManager.flush();
        entityManager.clear();   // the service must read everything back from the database
    }

    private Review reviewWithVector(Review review, float x, float y) {
        Review saved = reviewRepository.save(review);
        embeddingRepository.save(new ReviewEmbedding(saved, AppConstants.Ollama.EMBEDDING_MODEL, vector768(x, y)));
        return saved;
    }

    private static float[] vector768(float... first) {
        float[] vector = new float[768];
        System.arraycopy(first, 0, vector, 0, first.length);
        return vector;
    }

    @Test
    void results_comeClosestFirst_withSimilarityAndTheFullReview() {
        given(ollamaClient.embed("coffee please")).willReturn(vector768(1f, 0f));

        List<ReviewSearchResult> results = searchService.search("  coffee please  ", 10);   // spaces are stripped

        assertThat(results).extracting(result -> result.review().id())
                .containsExactly(coffee.getId(), tea.getId(), biryani.getId());
        assertThat(results.get(0).similarity()).isCloseTo(1.0, within(1e-6));   // same direction
        assertThat(results.get(1).similarity()).isCloseTo(0.8, within(1e-6));
        assertThat(results.get(2).similarity()).isCloseTo(0.0, within(1e-6));   // at a right angle: unrelated

        assertThat(results.get(0).review().placeName()).isEqualTo("Cafe One");   // user, place and dishes are loaded
        assertThat(results.get(0).review().username()).isEqualTo("asha");
        assertThat(results.get(0).review().dishes()).extracting("name").containsExactly("Filter coffee");
    }

    @Test
    void theQuestionVector_isNormalisedLikeTheReviews() {
        given(ollamaClient.embed(anyString())).willReturn(vector768(10f, 0f));   // length 10, not 1

        assertThat(searchService.search("coffee", 1).get(0).similarity()).isCloseTo(1.0, within(1e-6));
    }

    @Test
    void limit_isRespected() {
        given(ollamaClient.embed(anyString())).willReturn(vector768(0f, 1f));

        assertThat(searchService.search("biryani", 2)).extracting(result -> result.review().id())
                .containsExactly(biryani.getId(), tea.getId());
    }

    @Test
    void ollamaFailing_givesA503() {
        given(ollamaClient.embed(anyString())).willThrow(new IllegalStateException("Ollama down"));

        assertThatThrownBy(() -> searchService.search("coffee", 10))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
