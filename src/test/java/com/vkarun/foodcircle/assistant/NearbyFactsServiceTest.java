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
import com.vkarun.foodcircle.service.PlaceService;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

// The whole NEARBY facts step against the real test database (geohash search, ranking query, rating and dish queries
// all real), with a FAKE Ollama: the topic always gets the vector (1, 0, ...). A review vector (1, 0) is on topic,
// (0, 1) off topic. The user stands at (17.40, 78.40); places lie north of them, 0.01 degree of latitude ~ 1.1 km.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({NearbyFactsService.class, PlaceService.class, QueryEmbedder.class})
class NearbyFactsServiceTest {

    private static final double USER_LAT = 17.40;
    private static final double USER_LNG = 78.40;
    private static final float[] ON_TOPIC = vector768(1f, 0f);
    private static final float[] OFF_TOPIC = vector768(0f, 1f);

    @MockitoBean
    private OllamaClient ollamaClient;

    @Autowired
    private NearbyFactsService nearbyFactsService;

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

    private Place place(String name, PlaceCategory category, double latitude) {
        return placeRepository.save(
                new Place(OsmType.NODE, nextOsmId++, name, category, null, latitude, USER_LNG, null));
    }

    private Review review(Place place, int food, int ambience, float[] vector) {
        Review review = reviewRepository.save(new Review(asha, place, food, ambience, null));
        embeddingRepository.save(new ReviewEmbedding(review, AppConstants.Ollama.EMBEDDING_MODEL, vector));
        return review;
    }

    // A checked NEARBY intent, as IntentParser.checked would give it.
    private static AssistantIntent coffee(PlaceCategory category, AssistantIntent.Aspect aspect) {
        return new AssistantIntent(AssistantIntent.Type.NEARBY, null, 4.0, category, "coffee", aspect);
    }

    private NearbyFacts build(AssistantIntent intent) {
        entityManager.flush();   // native SQL sees only rows already sent to the database
        return nearbyFactsService.build(intent, USER_LAT, USER_LNG);
    }

    @Test
    void ranksByTheTopicRating_withAllNumbersForEachPlace() {
        Place good = place("Good Brew", PlaceCategory.CAFE, 17.42);        // ~2.2 km
        Review withDish = review(good, 5, 3, ON_TOPIC);
        withDish.addDish("Filter coffee", true);
        review(good, 5, 3, ON_TOPIC);
        review(good, 1, 1, OFF_TOPIC);                                     // counts for the rating, not the topic
        Place ok = place("Ok Beans", PlaceCategory.CAFE, 17.41);           // ~1.1 km: nearer, but worse coffee
        review(ok, 3, 3, ON_TOPIC);
        review(ok, 3, 3, ON_TOPIC);

        NearbyFacts facts = build(coffee(null, AssistantIntent.Aspect.FOOD));

        assertThat(facts.placesInRadius()).isEqualTo(2);
        assertThat(facts.places()).extracting(NearbyFacts.NearbyPlace::name).containsExactly("Good Brew", "Ok Beans");
        NearbyFacts.NearbyPlace first = facts.places().get(0);
        assertThat(first.distanceKm()).isEqualTo(2.2);
        assertThat(first.reviewCount()).isEqualTo(3);
        assertThat(first.rating()).isEqualTo(3.0);              // overall over all 3 reviews: (4.0 + 4.0 + 1.0) / 3
        assertThat(first.topicReviewCount()).isEqualTo(2);
        assertThat(first.topicRating()).isEqualTo(5.0);         // FOOD rating of the 2 on-topic reviews
        assertThat(first.topicDishes()).containsExactly(new PlaceFacts.DishCount("Filter coffee", 1, 0));
        assertThat(facts.places().get(1).topicDishes()).isEmpty();
    }

    @Test
    void categoryFilter_andPlacesOutsideTheCircle_areLeftOut() {
        Place restaurant = place("Coffee Restaurant", PlaceCategory.RESTAURANT, 17.41);
        review(restaurant, 5, 5, ON_TOPIC);
        review(restaurant, 5, 5, ON_TOPIC);
        Place farCafe = place("Far Cafe", PlaceCategory.CAFE, 17.50);      // ~11 km, outside 4 km
        review(farCafe, 5, 5, ON_TOPIC);
        review(farCafe, 5, 5, ON_TOPIC);
        Place cafe = place("Near Cafe", PlaceCategory.CAFE, 17.41);
        review(cafe, 4, 4, ON_TOPIC);
        review(cafe, 4, 4, ON_TOPIC);

        NearbyFacts facts = build(coffee(PlaceCategory.CAFE, AssistantIntent.Aspect.FOOD));

        assertThat(facts.placesInRadius()).isEqualTo(1);
        assertThat(facts.places()).extracting(NearbyFacts.NearbyPlace::name).containsExactly("Near Cafe");
    }

    @Test
    void noPlaceWithEnoughOnTopicReviews_givesAnEmptyList_withThePlacesLookedAt() {
        Place one = place("One Review", PlaceCategory.CAFE, 17.41);
        review(one, 5, 5, ON_TOPIC);                                       // only 1 on-topic review
        Place off = place("Off Topic", PlaceCategory.CAFE, 17.42);
        review(off, 5, 5, OFF_TOPIC);
        review(off, 5, 5, OFF_TOPIC);

        NearbyFacts facts = build(coffee(null, AssistantIntent.Aspect.OVERALL));

        assertThat(facts.placesInRadius()).isEqualTo(2);
        assertThat(facts.places()).isEmpty();
    }

    @Test
    void nothingInTheCircle_givesNoPlaces_andOllamaIsNotCalled() {
        place("Far Away", PlaceCategory.CAFE, 17.60);                      // ~22 km

        NearbyFacts facts = build(coffee(null, AssistantIntent.Aspect.FOOD));

        assertThat(facts.placesInRadius()).isZero();
        assertThat(facts.places()).isEmpty();
        verify(ollamaClient, never()).embed(anyString());
    }

    @Test
    void ollamaDown_isA503() {
        place("Near Cafe", PlaceCategory.CAFE, 17.41);
        given(ollamaClient.embed(anyString())).willThrow(new IllegalStateException("Ollama down"));

        assertThatThrownBy(() -> build(coffee(null, AssistantIntent.Aspect.FOOD)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
