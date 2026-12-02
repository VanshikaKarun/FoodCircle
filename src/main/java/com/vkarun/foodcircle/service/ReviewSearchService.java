package com.vkarun.foodcircle.service;

import com.vkarun.foodcircle.ai.OllamaClient;
import com.vkarun.foodcircle.ai.VectorMath;
import com.vkarun.foodcircle.common.ApiException;
import com.vkarun.foodcircle.common.AppConstants;
import com.vkarun.foodcircle.dto.ReviewResponse;
import com.vkarun.foodcircle.dto.ReviewSearchResult;
import com.vkarun.foodcircle.entity.Review;
import com.vkarun.foodcircle.repository.ReviewEmbeddingRepository;
import com.vkarun.foodcircle.repository.ReviewRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

// Semantic review search (D41): reviews whose MEANING is closest to the question, not reviews sharing its words.
// question -> Ollama vector -> pgvector finds the closest review vectors -> load those reviews -> results, closest first.
@Service
public class ReviewSearchService {

    private static final Logger log = LoggerFactory.getLogger(ReviewSearchService.class);

    private final OllamaClient ollamaClient;
    private final ReviewEmbeddingRepository embeddingRepository;
    private final ReviewRepository reviewRepository;

    public ReviewSearchService(OllamaClient ollamaClient, ReviewEmbeddingRepository embeddingRepository,
                               ReviewRepository reviewRepository) {
        this.ollamaClient = ollamaClient;
        this.embeddingRepository = embeddingRepository;
        this.reviewRepository = reviewRepository;
    }

    // No @Transactional on purpose: the Ollama call can take seconds and must not hold a database connection meanwhile.
    // Each repository call below runs in its own short read transaction.
    public List<ReviewSearchResult> search(String query, int limit) {
        float[] vector = embed(query.strip());

        List<ReviewEmbeddingRepository.Neighbour> hits =
                embeddingRepository.findClosest(vector, AppConstants.Ollama.EMBEDDING_MODEL, limit);

        // One query for all hit reviews; a map so each hit can find its review by id.
        List<Long> ids = hits.stream().map(ReviewEmbeddingRepository.Neighbour::getReviewId).toList();
        Map<Long, Review> reviewsById = reviewRepository.findWithDetailsByIdIn(ids).stream()
                .collect(Collectors.toMap(Review::getId, Function.identity()));

        // Walk the hits (already closest first) so the order from PostgreSQL is kept.
        List<ReviewSearchResult> results = hits.stream()
                .filter(hit -> reviewsById.containsKey(hit.getReviewId()))   // deleted between the two queries
                .map(hit -> new ReviewSearchResult(1 - hit.getDistance(), ReviewResponse.from(reviewsById.get(hit.getReviewId()))))
                .toList();
        log.debug("review search \"{}\" limit={} -> {} results", query, limit, results.size());
        return results;
    }

    // The question gets exactly the same treatment as the reviews: same model, normalised to length 1.
    private float[] embed(String query) {
        try {
            return VectorMath.normalise(ollamaClient.embed(query));
        } catch (RuntimeException e) {
            // Without the question's vector there is nothing to compare: an honest 503, not a 500 (user decision 4a).
            log.warn("review search: embedding the question failed: {}", e.toString());
            throw ApiException.serviceUnavailable("Search is not available right now. Please try again later.");
        }
    }
}
