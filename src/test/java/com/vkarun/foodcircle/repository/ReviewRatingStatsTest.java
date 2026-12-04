package com.vkarun.foodcircle.repository;

import com.vkarun.foodcircle.entity.OsmType;
import com.vkarun.foodcircle.entity.Place;
import com.vkarun.foodcircle.entity.PlaceCategory;
import com.vkarun.foodcircle.entity.User;
import com.vkarun.foodcircle.repository.ReviewRepository.PlaceRatingStats;
import com.vkarun.foodcircle.entity.Review;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

// ReviewRepository.findRatingStats against the real test database: the SQL averages (D13 rule) are worked out
// by hand below, so a wrong cast, a missing null rule or a wrong group by shows up as a wrong number.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class ReviewRatingStatsTest {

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

    private Place place(String name) {
        return placeRepository.save(
                new Place(OsmType.NODE, nextOsmId++, name, PlaceCategory.RESTAURANT, null, 17.4, 78.4, null));
    }

    private void review(Place place, Integer food, Integer ambience) {
        reviewRepository.save(new Review(asha, place, food, ambience, null));
    }

    @Test
    void averagesSkipMissingRatings_andOverallFollowsTheD13Rule() {
        Place place = place("Paradise");
        review(place, 4, 5);        // overall 4.5
        review(place, 2, null);     // overall 2.0 (food only)
        review(place, null, 3);     // overall 3.0 (ambience only)
        entityManager.flush();      // native SQL sees only rows already sent to the database

        List<PlaceRatingStats> rows = reviewRepository.findRatingStats(List.of(place.getId()));

        assertThat(rows).hasSize(1);
        PlaceRatingStats row = rows.get(0);
        assertThat(row.getPlaceId()).isEqualTo(place.getId());
        assertThat(row.getReviewCount()).isEqualTo(3);
        assertThat(row.getAvgFood()).isCloseTo(3.0, within(1e-9));          // (4 + 2) / 2: the ambience-only review is skipped
        assertThat(row.getAvgAmbience()).isCloseTo(4.0, within(1e-9));      // (5 + 3) / 2: the food-only review is skipped
        assertThat(row.getAvgOverall()).isCloseTo(9.5 / 3, within(1e-9));   // (4.5 + 2.0 + 3.0) / 3
    }

    @Test
    void oneRowPerPlace_onlyForTheGivenPlaces_andNoRowForAPlaceWithoutReviews() {
        Place first = place("Paradise");
        Place second = place("Paradise");
        Place noReviews = place("Paradise");
        Place notAsked = place("Bawarchi");
        review(first, 5, 5);
        review(second, 1, 1);
        review(second, 3, 3);
        review(notAsked, 4, 4);
        entityManager.flush();

        List<PlaceRatingStats> rows =
                reviewRepository.findRatingStats(List.of(first.getId(), second.getId(), noReviews.getId()));

        assertThat(rows).extracting(PlaceRatingStats::getPlaceId)
                .containsExactlyInAnyOrder(first.getId(), second.getId());
        PlaceRatingStats secondRow = rows.stream().filter(r -> r.getPlaceId().equals(second.getId())).findFirst().orElseThrow();
        assertThat(secondRow.getReviewCount()).isEqualTo(2);
        assertThat(secondRow.getAvgOverall()).isCloseTo(2.0, within(1e-9));
    }

    @Test
    void anAspectNobodyRated_hasANullAverage() {
        Place place = place("Paradise");
        review(place, 4, null);
        review(place, 2, null);
        entityManager.flush();

        PlaceRatingStats row = reviewRepository.findRatingStats(List.of(place.getId())).get(0);

        assertThat(row.getAvgAmbience()).isNull();
        assertThat(row.getAvgFood()).isCloseTo(3.0, within(1e-9));
    }
}
