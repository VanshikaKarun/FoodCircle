package com.vkarun.foodcircle.repository;

import com.vkarun.foodcircle.entity.OsmType;
import com.vkarun.foodcircle.entity.Place;
import com.vkarun.foodcircle.entity.PlaceCategory;
import com.vkarun.foodcircle.entity.Review;
import com.vkarun.foodcircle.entity.User;
import com.vkarun.foodcircle.repository.ReviewRepository.PlaceDishCount;
import com.vkarun.foodcircle.service.PlaceService;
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

// ReviewRepository.findDishCounts against the real test database: which dishes match the topic, how they are
// counted and grouped. Each test writes reviews with dishes, then checks the (place, dish, liked, disliked) rows.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class ReviewDishCountsTest {

    @Autowired
    private ReviewRepository reviewRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PlaceRepository placeRepository;

    @Autowired
    private EntityManager entityManager;

    private User asha;
    private long nextOsmId = 1;

    @BeforeEach
    void setUp() {
        asha = userRepository.save(new User("asha", "Asha", "not-a-real-hash"));
    }

    private Place place() {
        return placeRepository.save(
                new Place(OsmType.NODE, nextOsmId++, "Paradise", PlaceCategory.RESTAURANT, null, 17.4, 78.4, null));
    }

    // One review with one dish. The dish is saved together with the review (cascade).
    private void dish(Place place, String dishName, Boolean liked) {
        Review review = new Review(asha, place, 4, null, null);
        review.addDish(dishName, liked);
        reviewRepository.save(review);
    }

    private List<PlaceDishCount> counts(List<Long> placeIds, String text) {
        entityManager.flush();   // native SQL sees only rows already sent to the database
        return reviewRepository.findDishCounts(placeIds, PlaceService.likePattern(text));
    }

    @Test
    void countsLikedAndDislikedSeparately_forDishesContainingTheText_mostMentionedFirst() {
        Place place = place();
        dish(place, "Mutton biryani", true);
        dish(place, "Chicken biryani", true);
        dish(place, "Chicken biryani", true);
        dish(place, "Chicken biryani", false);
        dish(place, "Haleem", true);              // does not contain "biryani": left out

        List<PlaceDishCount> rows = counts(List.of(place.getId()), "biryani");

        assertThat(rows).extracting(PlaceDishCount::getDish, PlaceDishCount::getLiked, PlaceDishCount::getDisliked)
                .containsExactly(
                        tuple("Chicken biryani", 2L, 1L),   // 3 mentions: first
                        tuple("Mutton biryani", 1L, 0L));
    }

    @Test
    void dishesWithoutAnOpinion_areNotCounted() {
        Place place = place();
        dish(place, "Chicken biryani", true);
        dish(place, "Chicken biryani", null);
        dish(place, "Mutton biryani", null);       // only without opinion: no row at all

        List<PlaceDishCount> rows = counts(List.of(place.getId()), "biryani");

        assertThat(rows).extracting(PlaceDishCount::getDish, PlaceDishCount::getLiked, PlaceDishCount::getDisliked)
                .containsExactly(tuple("Chicken biryani", 1L, 0L));
    }

    @Test
    void spellingsThatDifferOnlyInCase_areOneDish() {
        Place place = place();
        dish(place, "Chicken Biryani", true);
        dish(place, "chicken biryani", false);

        List<PlaceDishCount> rows = counts(List.of(place.getId()), "BIRYANI");

        assertThat(rows).hasSize(1);
        // min() picks one spelling; which one depends on the database collation (English_United States.1252 put the
        // lowercase one first, seen 2026-12-04), so only "one of the two" is guaranteed.
        assertThat(rows.get(0).getDish()).isIn("Chicken Biryani", "chicken biryani");
        assertThat(rows.get(0).getLiked()).isEqualTo(1);
        assertThat(rows.get(0).getDisliked()).isEqualTo(1);
    }

    @Test
    void severalPlaces_eachGetTheirOwnRows_andOtherPlacesAreLeftOut() {
        Place first = place();
        Place second = place();
        Place notAsked = place();
        dish(first, "Chicken biryani", true);
        dish(second, "Chicken biryani", false);
        dish(notAsked, "Chicken biryani", true);

        List<PlaceDishCount> rows = counts(List.of(first.getId(), second.getId()), "biryani");

        assertThat(rows).extracting(PlaceDishCount::getPlaceId, PlaceDishCount::getLiked, PlaceDishCount::getDisliked)
                .containsExactly(
                        tuple(first.getId(), 1L, 0L),
                        tuple(second.getId(), 0L, 1L));
    }

    @Test
    void likeWildcardsInTheText_areMatchedAsPlainText() {
        Place place = place();
        dish(place, "Chicken biryani", true);
        dish(place, "100% veg thali", true);

        // Unescaped, "%" would match every dish; escaped it matches only names that really contain "%".
        assertThat(counts(List.of(place.getId()), "%"))
                .extracting(PlaceDishCount::getDish).containsExactly("100% veg thali");
    }
}
