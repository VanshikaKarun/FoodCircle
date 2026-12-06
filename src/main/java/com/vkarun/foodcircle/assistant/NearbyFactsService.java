package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.ai.QueryEmbedder;
import com.vkarun.foodcircle.common.AppConstants;
import com.vkarun.foodcircle.dto.NearbyPlaceResponse;
import com.vkarun.foodcircle.repository.ReviewEmbeddingRepository;
import com.vkarun.foodcircle.repository.ReviewEmbeddingRepository.PlaceTopicScore;
import com.vkarun.foodcircle.repository.ReviewRepository;
import com.vkarun.foodcircle.repository.ReviewRepository.PlaceDishCount;
import com.vkarun.foodcircle.repository.ReviewRepository.PlaceRatingStats;
import com.vkarun.foodcircle.service.PlaceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Assistant NEARBY path (user decisions 2026-12-06): the facts for "good coffee near me".
//   1. open places in the circle, nearest first, optionally only one category   (PlaceService.findNearby, geohash)
//   2. the topic's vector, made once for this question                          (Ollama embedding)
//   3. the best places for the topic, ranked inside PostgreSQL                  (findTopPlacesForTopic)
//   4. ratings and matching dishes of just those places                         (findRatingStats, findDishCounts)
// No model writes anything here: Java ranks, and Java writes the answer from these facts.
@Service
public class NearbyFactsService {

    private static final Logger log = LoggerFactory.getLogger(NearbyFactsService.class);

    // How many places the answer lists (user decision 2026-12-06).
    static final int MAX_PLACES = 5;
    // A place needs at least this many on-topic reviews to be ranked (one review is too little evidence).
    static final int MIN_TOPIC_REVIEWS = 2;

    private final PlaceService placeService;
    private final ReviewEmbeddingRepository embeddingRepository;
    private final ReviewRepository reviewRepository;
    private final QueryEmbedder queryEmbedder;

    public NearbyFactsService(PlaceService placeService, ReviewEmbeddingRepository embeddingRepository,
                              ReviewRepository reviewRepository, QueryEmbedder queryEmbedder) {
        this.placeService = placeService;
        this.embeddingRepository = embeddingRepository;
        this.reviewRepository = reviewRepository;
        this.queryEmbedder = queryEmbedder;
    }

    // No @Transactional on purpose, as in PlaceFactsService: the Ollama call must not hold a database connection.
    // intent must be a checked NEARBY intent (IntentParser.checked): radiusKm and aspect are never null then.
    public NearbyFacts build(AssistantIntent intent, double latitude, double longitude) {
        // 1. The places in the circle, then the category filter (null = every kind of place).
        List<NearbyPlaceResponse> inRadius = new ArrayList<>();
        for (NearbyPlaceResponse place : placeService.findNearby(latitude, longitude, intent.radiusKm())) {
            if (intent.category() == null || place.category() == intent.category()) {
                inRadius.add(place);
            }
        }
        if (inRadius.isEmpty()) {
            return facts(intent, 0, List.of());   // nothing around: answered without calling Ollama
        }

        // 2. The topic's vector.
        float[] topicVector = queryEmbedder.embed(intent.lookingFor());

        // 3. The ranking, done by PostgreSQL: at most MAX_PLACES rows, best first.
        Map<Long, NearbyPlaceResponse> placeById = new HashMap<>();
        for (NearbyPlaceResponse place : inRadius) {
            placeById.put(place.id(), place);
        }
        List<PlaceTopicScore> top = embeddingRepository.findTopPlacesForTopic(topicVector,
                AppConstants.Ollama.EMBEDDING_MODEL, placeById.keySet(), intent.aspect().name(),
                TopicSearch.MIN_SIMILARITY, MIN_TOPIC_REVIEWS, MAX_PLACES);
        if (top.isEmpty()) {
            return facts(intent, inRadius.size(), List.of());
        }

        // 4. Ratings and dishes of the ranked places only (two queries, whatever the number of places).
        List<Long> topIds = new ArrayList<>();
        for (PlaceTopicScore score : top) {
            topIds.add(score.getPlaceId());
        }
        Map<Long, PlaceRatingStats> statsById = new HashMap<>();
        for (PlaceRatingStats stats : reviewRepository.findRatingStats(topIds)) {
            statsById.put(stats.getPlaceId(), stats);
        }
        Map<Long, List<PlaceFacts.DishCount>> dishesById = new HashMap<>();
        for (PlaceDishCount row : reviewRepository.findDishCounts(topIds, PlaceService.likePattern(intent.lookingFor()))) {
            dishesById.computeIfAbsent(row.getPlaceId(), id -> new ArrayList<>())
                    .add(new PlaceFacts.DishCount(row.getDish(), (int) row.getLiked(), (int) row.getDisliked()));
        }

        // 5. One NearbyPlace per ranked row, in the ranking's order.
        List<NearbyFacts.NearbyPlace> places = new ArrayList<>();
        for (PlaceTopicScore score : top) {
            NearbyPlaceResponse place = placeById.get(score.getPlaceId());
            PlaceRatingStats stats = statsById.get(score.getPlaceId());   // never null: a ranked place has reviews
            places.add(new NearbyFacts.NearbyPlace(place.name(), place.address(),
                    RatingMath.round1(place.distanceKm()),
                    RatingMath.round1(stats.getAvgOverall()), (int) stats.getReviewCount(),
                    RatingMath.round1(score.getTopicRating()), (int) score.getTopicReviewCount(),
                    dishesById.getOrDefault(score.getPlaceId(), List.of())));
        }

        log.debug("nearby facts \"{}\" ({}) radius={}km: {} places in radius, {} ranked",
                intent.lookingFor(), intent.aspect(), intent.radiusKm(), inRadius.size(), places.size());
        return facts(intent, inRadius.size(), places);
    }

    private static NearbyFacts facts(AssistantIntent intent, int placesInRadius, List<NearbyFacts.NearbyPlace> places) {
        return new NearbyFacts(intent.lookingFor(), intent.aspect(), intent.radiusKm(), intent.category(),
                placesInRadius, places);
    }

}
