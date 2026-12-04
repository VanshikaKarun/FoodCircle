package com.vkarun.foodcircle.assistant;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

// Everything Java found for a PLACE question (D41, decisions 2026-12-03). Serialised to JSON and given to call 2, which
// only puts these facts into words: Java does all counting, averaging, distances and the on-topic decision.
// Null fields are left out of the JSON, so the prompt stays short and the model never sees "null".
// Example: "Is Paradise's biryani good?" -> nearest Paradise 1.0 km has no biryani reviews, another one 5.0 km away has.
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlaceFacts(
        // The name we searched for, as call 1 gave it ("Paradise").
        String askedName,
        // What the user asked about ("biryani"): the text the reviews were ranked against.
        String lookingFor,
        // Where the on-topic reviews were found. Spelled out so the model does not have to work it out from which
        // fields are present.
        TopicResult topicResult,
        // All open branches with the chosen name together.
        Chain chain,
        // The branch closest to the user: always present.
        Branch nearestBranch,
        // Only for AT_OTHER_BRANCH: the nearest other branch that has on-topic reviews.
        Branch topicBranch,
        // Always "straight-line distance": we have no road routing, and the answer must say so.
        String distanceNote) {

    public enum TopicResult {
        AT_NEAREST,        // the nearest branch has reviews about lookingFor
        AT_OTHER_BRANCH,   // it has none, but another branch has: see topicBranch
        NOT_FOUND          // no branch has any
    }

    // Overview over all open branches. avgOverall is null when no branch has a review yet.
    public record Chain(int openBranches, Double avgOverall, int reviewCount) {
    }

    // One branch. The averages and reviewCount cover ALL its reviews; the topic fields only the on-topic ones.
    // Averages are rounded to one decimal and null when the branch has no rating of that kind.
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Branch(
            String name,
            String address,          // often null in OSM data (D23)
            double distanceKm,       // rounded to 0.1 km
            Double avgFood,
            Double avgAmbience,
            Double avgOverall,
            int reviewCount,
            // The topic = what the user asked about (lookingFor, e.g. "biryani"). When nothing about it was found:
            // topicFound false, count 0, both lists empty.
            boolean topicFound,
            int topicReviewCount,              // on-topic reviews among the 30 closest we look at, so at most 30
            List<DishCount> topicDishes,       // dishes whose name contains lookingFor, e.g. "Chicken biryani"
            List<TopicReview> topicReviews) {  // the on-topic reviews, most similar first
    }

    // How often a dish was marked liked / disliked in the branch's reviews (dishes listed without an opinion are not
    // counted; user decision 2026-12-03: "10 liked, 1 disliked" is enough).
    public record DishCount(String dish, int liked, int disliked) {
    }

    // One on-topic review: its overall rating (null if somehow missing) and its text (possibly shortened).
    public record TopicReview(Double overallRating, String text) {
    }
}
