package com.vkarun.foodcircle.ai;

import com.vkarun.foodcircle.common.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

// The vector of a user's text during a web request (search question, assistant topic), in one place
// (user decision 2026-12-06: shared component, not a parent class). Used by ReviewSearchService, PlaceFactsService
// and NearbyFactsService.
// If Ollama fails, the request cannot be answered, so the caller gets an honest 503 instead of a 500.
// Not for the backfill: ReviewEmbeddingService calls OllamaClient.embed directly, because an error there must stop
// the whole run (decision g).
@Component
public class QueryEmbedder {

    private static final Logger log = LoggerFactory.getLogger(QueryEmbedder.class);

    static final String NOT_AVAILABLE = "This feature is not available right now. Please try again later.";

    private final OllamaClient ollamaClient;

    public QueryEmbedder(OllamaClient ollamaClient) {
        this.ollamaClient = ollamaClient;
    }

    public float[] embed(String text) {
        try {
            return ollamaClient.embed(text);   // same model as the reviews, already normalised by the client
        } catch (RuntimeException e) {
            // Ollama down, timeout, HTTP error or empty answer: all RuntimeExceptions.
            log.warn("embedding a request text failed: {}", e.toString());
            throw ApiException.serviceUnavailable(NOT_AVAILABLE);
        }
    }
}
