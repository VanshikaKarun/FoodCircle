package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.entity.Place;
import com.vkarun.foodcircle.repository.ReviewRepository.PlaceRatingStats;

import java.util.Collection;
import java.util.List;

// Assistant PLACE path, piece 3b-1: turns the per-place rows of ReviewRepository.findRatingStats into the numbers of
// PlaceFacts. Plain Java (no Spring, no database), so it is unit-tested with hand-made rows.
final class RatingMath {

    private RatingMath() {
    }

    // How many review texts go to the model per branch. The first live run sent 24 and the small model then dropped
    // rules (no distance, no chain sentence) and took ~13 s; 8 is a starting value (user, 2026-12-04).
    static final int MAX_REVIEW_TEXTS = 8;

    // Everything about one branch, built in one go.
    //   stats:        its row from findRatingStats, or null when it has no reviews (the query returns no row then)
    //   topicDishes:  its dishes about the topic (findDishCounts), empty when none
    //   topicReviews: ALL its reviews about the topic (vector search above the cutoff), most similar first, empty when none
    // The topic counts as found when either list has something. topicReviewCount counts all of them; only the first
    // MAX_REVIEW_TEXTS texts are kept as a sample for the model.
    static PlaceFacts.Branch branch(BranchFinder.Branch branch, PlaceRatingStats stats,
                                    List<PlaceFacts.DishCount> topicDishes, List<PlaceFacts.TopicReview> topicReviews) {
        Place place = branch.place();
        boolean topicFound = !topicDishes.isEmpty() || !topicReviews.isEmpty();

        Double rating = null;
        Double foodRating = null;
        int reviewCount = 0;
        if (stats != null) {
            rating = round1(stats.getAvgOverall());
            foodRating = round1(stats.getAvgFood());
            reviewCount = (int) stats.getReviewCount();
        }

        List<PlaceFacts.TopicReview> sample = topicReviews.subList(0, Math.min(MAX_REVIEW_TEXTS, topicReviews.size()));

        return new PlaceFacts.Branch(place.getName(), place.getAddress(), round1(branch.distanceKm()),
                rating, foodRating, reviewCount,
                topicFound, topicReviews.size(), topicDishes, List.copyOf(sample));
    }

    // The chain overview. allStats = the rows of all branches (branches without reviews have none).
    // The average is weighted by review count, so it equals the average over all the chain's reviews: a branch with
    // 28 reviews counts 7 times as much as one with 4. avgOverall is never null in a row: every review has at least
    // one rating (database check), so every place with a row has an overall average.
    static PlaceFacts.Chain chain(int openBranches, Collection<PlaceRatingStats> allStats) {
        long reviewCount = 0;
        double weightedSum = 0;
        for (PlaceRatingStats stats : allStats) {
            reviewCount += stats.getReviewCount();
            weightedSum += stats.getAvgOverall() * stats.getReviewCount();
        }
        Double rating = reviewCount == 0 ? null : round1(weightedSum / reviewCount);
        return new PlaceFacts.Chain(openBranches, rating, (int) reviewCount);
    }

    // One decimal, as shown to the user (3.6607 -> 3.7). null stays null.
    static Double round1(Double value) {
        return value == null ? null : Math.round(value * 10) / 10.0;
    }
}
