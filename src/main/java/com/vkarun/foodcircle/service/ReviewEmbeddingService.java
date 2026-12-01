package com.vkarun.foodcircle.service;

import com.vkarun.foodcircle.ai.OllamaClient;
import com.vkarun.foodcircle.ai.VectorMath;
import com.vkarun.foodcircle.common.AppConstants;
import com.vkarun.foodcircle.entity.Review;
import com.vkarun.foodcircle.entity.ReviewEmbedding;
import com.vkarun.foodcircle.repository.ReviewEmbeddingRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

// Gives reviews their vector, one batch at a time (D41 piece 4b). Called only by the --embed-reviews runner.
@Service
public class ReviewEmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(ReviewEmbeddingService.class);

    private static final int BATCH_SIZE = 100;   // user decision 2026-11-29

    private final ReviewEmbeddingRepository embeddingRepository;
    private final OllamaClient ollamaClient;

    public ReviewEmbeddingService(ReviewEmbeddingRepository embeddingRepository, OllamaClient ollamaClient) {
        this.embeddingRepository = embeddingRepository;
        this.ollamaClient = ollamaClient;
    }

    // Embeds up to BATCH_SIZE reviews that have no vector and an id above afterId.
    // Returns the id of the last review handled (saved or skipped), or afterId itself when none was left:
    // the caller stops when the returned id equals the one it passed in.
    // One transaction per batch: if Ollama fails half-way, this batch is rolled back, earlier batches stay saved.
    @Transactional
    public long embedBatch(long afterId) {
        List<Review> reviews = embeddingRepository.findReviewsWithoutEmbedding(afterId, Limit.of(BATCH_SIZE));
        if (reviews.isEmpty()) {
            return afterId;
        }

        int saved = 0;
        int skipped = 0;
        for (Review review : reviews) {
            Optional<String> text = EmbeddingText.of(review);
            if (text.isEmpty()) {
                skipped++;   // no text and no dishes: nothing to embed
                continue;
            }
            float[] vector = VectorMath.normalise(ollamaClient.embed(text.get()));
            embeddingRepository.save(new ReviewEmbedding(review, AppConstants.Ollama.EMBEDDING_MODEL, vector));
            saved++;
        }

        long lastId = reviews.get(reviews.size() - 1).getId();   // list is ordered by id, so the last one is the biggest
        log.info("embedding batch after id {}: {} saved, {} skipped, last id {}", afterId, saved, skipped, lastId);
        return lastId;
    }
}
