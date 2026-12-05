package com.vkarun.foodcircle.assistant;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// Plain unit test: hand-made facts in, the exact sentences out.
class FactSentencesTest {

    private static final PlaceFacts.Chain CHAIN = new PlaceFacts.Chain(8, 3.6, 78);

    private static PlaceFacts.Branch branch(double km, Double rating, int reviews, int topicReviews,
                                            List<PlaceFacts.DishCount> dishes) {
        return new PlaceFacts.Branch("Paradise", null, km, rating, 4.4, reviews, topicReviews > 0 || !dishes.isEmpty(),
                topicReviews, dishes, List.of());
    }

    @Test
    void atNearest_distanceRatingChainThenTopic() {
        PlaceFacts.Branch nearest = branch(1.6, 3.7, 28, 24, List.of(
                new PlaceFacts.DishCount("Chicken biryani", 19, 0),
                new PlaceFacts.DishCount("Mutton biryani", 7, 0)));
        PlaceFacts facts = new PlaceFacts("Paradise", "biryani", PlaceFacts.TopicResult.AT_NEAREST,
                CHAIN, nearest, null, "straight-line distance");

        assertThat(FactSentences.write(facts)).isEqualTo(
                "The nearest Paradise is about 1.6 km away in a straight line, rated 3.7 out of 5 from 28 reviews."
                        + " There are 8 open Paradise branches, rated 3.6 out of 5 on average over 78 reviews."
                        + " 24 reviews mention biryani."
                        + " Chicken biryani was liked 19 times and disliked 0 times;"
                        + " Mutton biryani was liked 7 times and disliked 0 times.");
    }

    @Test
    void atOtherBranch_nearestHasNothing_thenTheOtherBranchWithItsAddress() {
        PlaceFacts.Branch nearest = branch(1.1, 3.0, 1, 0, List.of());
        PlaceFacts.Branch other = new PlaceFacts.Branch("Paradise", "MG Road", 5.6, 5.0, 5.0, 1, true, 1,
                List.of(new PlaceFacts.DishCount("Chicken biryani", 1, 0)), List.of());
        PlaceFacts facts = new PlaceFacts("Paradise", "biryani", PlaceFacts.TopicResult.AT_OTHER_BRANCH,
                new PlaceFacts.Chain(4, 3.7, 3), nearest, other, "straight-line distance");

        assertThat(FactSentences.write(facts)).isEqualTo(
                "The nearest Paradise is about 1.1 km away in a straight line, rated 3.0 out of 5 from 1 review,"
                        + " but none of its reviews mention biryani."
                        + " There are 4 open Paradise branches, rated 3.7 out of 5 on average over 3 reviews."
                        + " Another Paradise branch (MG Road) is about 5.6 km away in a straight line,"
                        + " rated 5.0 out of 5 from 1 review."
                        + " 1 review mentions biryani."
                        + " Chicken biryani was liked 1 time and disliked 0 times.");
    }

    @Test
    void notFound_saysSoFirst_thenTheNearestAndTheChain() {
        PlaceFacts facts = new PlaceFacts("Paradise", "haleem", PlaceFacts.TopicResult.NOT_FOUND,
                CHAIN, branch(1.6, 3.7, 28, 0, List.of()), null, "straight-line distance");

        assertThat(FactSentences.write(facts)).isEqualTo(
                "No review of any Paradise branch mentions haleem."
                        + " The nearest Paradise is about 1.6 km away in a straight line, rated 3.7 out of 5 from 28 reviews."
                        + " There are 8 open Paradise branches, rated 3.6 out of 5 on average over 78 reviews.");
    }

    @Test
    void singlePlaceWithoutReviews_noChainSentence_andNoReviewsYet() {
        PlaceFacts facts = new PlaceFacts("Cafe X", "coffee", PlaceFacts.TopicResult.NOT_FOUND,
                new PlaceFacts.Chain(1, null, 0),
                new PlaceFacts.Branch("Cafe X", null, 0.4, null, null, 0, false, 0, List.of(), List.of()),
                null, "straight-line distance");

        assertThat(FactSentences.write(facts)).isEqualTo(
                "No review of any Cafe X branch mentions coffee."
                        + " The nearest Cafe X is about 0.4 km away in a straight line, with no reviews yet.");
    }

    @Test
    void chainWithoutAnyReviews_saysNoneWithReviewsYet() {
        PlaceFacts facts = new PlaceFacts("Paradise", "biryani", PlaceFacts.TopicResult.NOT_FOUND,
                new PlaceFacts.Chain(3, null, 0),
                new PlaceFacts.Branch("Paradise", null, 2.0, null, null, 0, false, 0, List.of(), List.of()),
                null, "straight-line distance");

        assertThat(FactSentences.write(facts)).endsWith("There are 3 open Paradise branches, none with reviews yet.");
    }
}
