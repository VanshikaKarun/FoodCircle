package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.entity.OsmType;
import com.vkarun.foodcircle.entity.Place;
import com.vkarun.foodcircle.entity.PlaceCategory;
import com.vkarun.foodcircle.repository.ReviewRepository.PlaceRatingStats;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// Plain unit test: no Spring, no database. The rating rows are made by hand, so every expected number is known.
class RatingMathTest {

    private static final Place PARADISE =
            new Place(OsmType.NODE, 1L, "Paradise", PlaceCategory.RESTAURANT, null, 17.4, 78.4, "MG Road");

    // A hand-made row of findRatingStats (in the app, Spring builds these from the query result).
    private static PlaceRatingStats stats(long reviewCount, Double avgFood, Double avgAmbience, Double avgOverall) {
        return new PlaceRatingStats() {
            public Long getPlaceId() { return 1L; }
            public long getReviewCount() { return reviewCount; }
            public Double getAvgFood() { return avgFood; }
            public Double getAvgAmbience() { return avgAmbience; }
            public Double getAvgOverall() { return avgOverall; }
        };
    }

    @Test
    void branch_withReviewsButNothingOnTopic_roundsTheNumbers_andTopicIsNotFound() {
        // The real numbers of place 888 (measured 2026-12-03).
        PlaceFacts.Branch branch = RatingMath.branch(new BranchFinder.Branch(PARADISE, 1.1131),
                stats(28, 4.434782608695652, 2.88, 3.6607142857142856), List.of(), List.of());

        assertThat(branch.name()).isEqualTo("Paradise");
        assertThat(branch.address()).isEqualTo("MG Road");
        assertThat(branch.distanceKm()).isEqualTo(1.1);
        assertThat(branch.avgFood()).isEqualTo(4.4);
        assertThat(branch.avgAmbience()).isEqualTo(2.9);
        assertThat(branch.avgOverall()).isEqualTo(3.7);
        assertThat(branch.reviewCount()).isEqualTo(28);
        assertThat(branch.topicFound()).isFalse();
        assertThat(branch.topicReviewCount()).isZero();
        assertThat(branch.topicDishes()).isEmpty();
        assertThat(branch.topicReviews()).isEmpty();
    }

    @Test
    void branch_withTopicReviewsOrDishes_topicIsFound() {
        List<PlaceFacts.DishCount> dishes = List.of(new PlaceFacts.DishCount("Chicken biryani", 19, 0));
        List<PlaceFacts.TopicReview> reviews = List.of(
                new PlaceFacts.TopicReview(4.5, "Best biryani in town"),
                new PlaceFacts.TopicReview(4.0, "Biryani good, service slow"));
        BranchFinder.Branch paradise = new BranchFinder.Branch(PARADISE, 1.1);
        PlaceRatingStats stats = stats(28, 4.4, 2.9, 3.7);

        PlaceFacts.Branch both = RatingMath.branch(paradise, stats, dishes, reviews);
        assertThat(both.topicFound()).isTrue();
        assertThat(both.topicReviewCount()).isEqualTo(2);
        assertThat(both.topicDishes()).isEqualTo(dishes);
        assertThat(both.topicReviews()).isEqualTo(reviews);

        // Either list alone is enough: a dish row proves the topic even when no review text matched, and the other way round.
        assertThat(RatingMath.branch(paradise, stats, dishes, List.of()).topicFound()).isTrue();
        assertThat(RatingMath.branch(paradise, stats, List.of(), reviews).topicFound()).isTrue();
    }

    @Test
    void branch_withoutReviews_hasZeroReviewsAndNoAverages() {
        PlaceFacts.Branch branch = RatingMath.branch(new BranchFinder.Branch(PARADISE, 5.04), null, List.of(), List.of());

        assertThat(branch.distanceKm()).isEqualTo(5.0);
        assertThat(branch.reviewCount()).isZero();
        assertThat(branch.avgFood()).isNull();
        assertThat(branch.avgAmbience()).isNull();
        assertThat(branch.avgOverall()).isNull();
        assertThat(branch.topicFound()).isFalse();
    }

    @Test
    void chain_weightsEachBranchByItsReviewCount() {
        // 1 review of 5.0 and 3 reviews of 1.0: over all 4 reviews (5 + 1 + 1 + 1) / 4 = 2.0.
        // A plain average of the two branch averages would wrongly give (5.0 + 1.0) / 2 = 3.0.
        PlaceFacts.Chain chain = RatingMath.chain(5, List.of(stats(1, 5.0, null, 5.0), stats(3, 1.0, null, 1.0)));

        assertThat(chain.openBranches()).isEqualTo(5);
        assertThat(chain.reviewCount()).isEqualTo(4);
        assertThat(chain.avgOverall()).isEqualTo(2.0);
    }

    @Test
    void chain_withoutAnyReviews_hasNoAverage() {
        PlaceFacts.Chain chain = RatingMath.chain(3, List.of());

        assertThat(chain.openBranches()).isEqualTo(3);
        assertThat(chain.reviewCount()).isZero();
        assertThat(chain.avgOverall()).isNull();
    }

    @Test
    void round1_roundsToOneDecimal_andKeepsNull() {
        assertThat(RatingMath.round1(3.6607)).isEqualTo(3.7);
        assertThat(RatingMath.round1(4.44)).isEqualTo(4.4);
        assertThat(RatingMath.round1(2.0)).isEqualTo(2.0);
        assertThat(RatingMath.round1(null)).isNull();
    }
}
