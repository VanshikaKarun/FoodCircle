package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.entity.PlaceCategory;

import java.util.List;

// Everything Java found for a NEARBY question ("good coffee near me"), built by NearbyFactsService.
// Java writes the whole answer from it (no call 2 on this path, user decision 2026-12-06).
//   placesInRadius: open places in the circle (after the category filter), so "nothing found" can say how many
//                   were looked at
//   places:         the best places for the topic, best first, at most NearbyFactsService.MAX_PLACES; empty = none
public record NearbyFacts(String lookingFor, AssistantIntent.Aspect aspect, double radiusKm, PlaceCategory category,
                          int placesInRadius, List<NearbyPlace> places) {

    // One ranked place.
    //   rating, reviewCount:          over ALL its reviews (rating null when it has none; cannot happen for a ranked
    //                                 place, which has at least 2 reviews)
    //   topicRating, topicReviewCount: over its on-topic reviews only, using the aspect's rating (the ranking numbers)
    //   topicDishes:                  its dishes whose name contains lookingFor, most mentioned first; often empty
    public record NearbyPlace(String name, String address, double distanceKm, Double rating, int reviewCount,
                              double topicRating, int topicReviewCount, List<PlaceFacts.DishCount> topicDishes) {
    }
}
