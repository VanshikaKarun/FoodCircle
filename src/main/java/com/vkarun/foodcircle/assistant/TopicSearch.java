package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.common.AppConstants;
import com.vkarun.foodcircle.entity.Review;
import com.vkarun.foodcircle.repository.ReviewEmbeddingRepository;
import com.vkarun.foodcircle.repository.ReviewEmbeddingRepository.PlaceNeighbour;
import com.vkarun.foodcircle.repository.ReviewRepository;
import com.vkarun.foodcircle.repository.ReviewRepository.PlaceDishCount;
import com.vkarun.foodcircle.service.PlaceService;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Assistant PLACE path (piece 3b-2): what ONE place's reviews say about the topic (lookingFor, e.g. "biryani").
// Two sources, both from the database:
//   - reviews: the 30 reviews whose vectors are closest to the topic's vector, kept only if similar enough
//   - dishes:  dishes whose name contains the topic word, with liked / disliked counts
// The topic's vector is made by the caller (one Ollama call per question), so this class never calls Ollama and its
// tests need no model.
@Component
public class TopicSearch {

    // How many of the closest reviews we look at (decision iv): enough for the answer, small enough for the prompt.
    static final int MAX_TOPIC_REVIEWS = 30;
    // A review is "about the topic" from this similarity up (decision vii). PROVISIONAL: chosen from the first live
    // run (relevant 0.62-0.80, unrelated 0.53-0.57); to be tuned with the 30-question evaluation.
    static final double MIN_SIMILARITY = 0.60;

    private final ReviewEmbeddingRepository embeddingRepository;
    private final ReviewRepository reviewRepository;

    public TopicSearch(ReviewEmbeddingRepository embeddingRepository, ReviewRepository reviewRepository) {
        this.embeddingRepository = embeddingRepository;
        this.reviewRepository = reviewRepository;
    }

    // The two lists RatingMath.branch needs. Both empty = this place has nothing about the topic.
    public record Result(List<PlaceFacts.DishCount> dishes, List<PlaceFacts.TopicReview> reviews) {
    }

    // topicVector: the topic's vector from OllamaClient.embed (normalised there, as the stored review vectors are).
    public Result search(Long placeId, float[] topicVector, String topic) {
        return new Result(topicDishes(placeId, topic), topicReviews(placeId, topicVector));
    }

    // Reviews of the place about the topic, most similar first.
    private List<PlaceFacts.TopicReview> topicReviews(Long placeId, float[] topicVector) {
        // 1. The closest review vectors of this place (pgvector sorts, at most MAX_TOPIC_REVIEWS).
        List<PlaceNeighbour> hits = embeddingRepository.findClosestInPlaces(
                topicVector, AppConstants.Ollama.EMBEDDING_MODEL, List.of(placeId), MAX_TOPIC_REVIEWS);

        // 2. Keep only the ones similar enough. similarity = 1 - cosine distance (1 = same meaning).
        List<Long> keptIds = new ArrayList<>();
        for (PlaceNeighbour hit : hits) {
            if (1 - hit.getDistance() >= MIN_SIMILARITY) {
                keptIds.add(hit.getReviewId());
            }
        }

        // 3. Load those reviews in one query, then put them back in the order of the hits (closest first).
        Map<Long, Review> reviewsById = new HashMap<>();
        for (Review review : reviewRepository.findAllById(keptIds)) {
            reviewsById.put(review.getId(), review);
        }
        List<PlaceFacts.TopicReview> result = new ArrayList<>();
        for (Long id : keptIds) {
            Review review = reviewsById.get(id);
            if (review != null) {   // null only if the review was deleted between the two queries
                Double overall = review.getOverallRating() == null ? null : review.getOverallRating().doubleValue();
                result.add(new PlaceFacts.TopicReview(overall, review.getText()));
            }
        }
        return result;
    }

    // Dishes of the place whose name contains the topic (e.g. "biryani" -> "Chicken biryani"), most mentioned first.
    private List<PlaceFacts.DishCount> topicDishes(Long placeId, String topic) {
        List<PlaceFacts.DishCount> result = new ArrayList<>();
        for (PlaceDishCount row : reviewRepository.findDishCounts(List.of(placeId), PlaceService.likePattern(topic))) {
            result.add(new PlaceFacts.DishCount(row.getDish(), (int) row.getLiked(), (int) row.getDisliked()));
        }
        return result;
    }
}
