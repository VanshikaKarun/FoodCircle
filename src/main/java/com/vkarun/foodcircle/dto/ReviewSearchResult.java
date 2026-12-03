package com.vkarun.foodcircle.dto;

// One semantic search hit: how close the review's meaning is to the question (cosine similarity, 1 = same meaning),
// and the review itself in the same shape as everywhere else in the API.
public record ReviewSearchResult(double similarity, ReviewResponse review) {
}
