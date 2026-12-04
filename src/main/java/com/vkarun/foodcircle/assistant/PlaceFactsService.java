package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.ai.OllamaClient;
import com.vkarun.foodcircle.common.ApiException;
import com.vkarun.foodcircle.repository.ReviewRepository;
import com.vkarun.foodcircle.repository.ReviewRepository.PlaceRatingStats;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// Assistant PLACE path (D41): collects every fact for "Is Paradise's biryani good?" before call 2 writes the answer.
//   1. the branches of the named place, nearest first           (BranchFinder)
//   2. the topic's vector, made once for this question          (Ollama embedding)
//   3. the ratings of all branches -> the chain overview         (findRatingStats, RatingMath)
//   4. what the nearest branch's reviews say about the topic     (TopicSearch, RatingMath)
// Java does all the counting and deciding; the model only words the result.
@Service
public class PlaceFactsService {

    private static final Logger log = LoggerFactory.getLogger(PlaceFactsService.class);

    // We have no road routing (D41): every distance is a straight line, and the answer must say so.
    static final String DISTANCE_NOTE = "straight-line distance";

    private final BranchFinder branchFinder;
    private final TopicSearch topicSearch;
    private final ReviewRepository reviewRepository;
    private final OllamaClient ollamaClient;

    public PlaceFactsService(BranchFinder branchFinder, TopicSearch topicSearch, ReviewRepository reviewRepository,
                             OllamaClient ollamaClient) {
        this.branchFinder = branchFinder;
        this.topicSearch = topicSearch;
        this.reviewRepository = reviewRepository;
        this.ollamaClient = ollamaClient;
    }

    // The facts for a question about one named place, or empty when no place has that name (the caller then replies
    // "not found" without calling the model). No @Transactional on purpose: the Ollama call can take seconds and must
    // not hold a database connection meanwhile; each repository call runs in its own short transaction.
    public Optional<PlaceFacts> build(String placeName, String lookingFor, double latitude, double longitude) {
        // 1. The branches, nearest first. None = nothing to answer about.
        List<BranchFinder.Branch> branches = branchFinder.find(placeName, latitude, longitude).branches();
        if (branches.isEmpty()) {
            return Optional.empty();
        }

        // 2. The topic's vector: one Ollama call per question.
        float[] topicVector = embed(lookingFor);

        // 3. Ratings of all branches in one query, kept by place id. A branch without reviews has no entry.
        List<Long> placeIds = new ArrayList<>();
        for (BranchFinder.Branch branch : branches) {
            placeIds.add(branch.place().getId());
        }
        Map<Long, PlaceRatingStats> statsByPlaceId = new HashMap<>();
        for (PlaceRatingStats stats : reviewRepository.findRatingStats(placeIds)) {
            statsByPlaceId.put(stats.getPlaceId(), stats);
        }
        PlaceFacts.Chain chain = RatingMath.chain(branches.size(), statsByPlaceId.values());

        // 4. The nearest branch, with what its reviews say about the topic.
        BranchFinder.Branch nearest = branches.get(0);
        PlaceFacts.Branch nearestFacts = branchFacts(nearest, statsByPlaceId, topicVector, lookingFor);

        // 5. Decide where the topic was found.
        PlaceFacts.TopicResult topicResult;
        PlaceFacts.Branch topicBranch = null;   // only set when another branch has it
        if (nearestFacts.topicFound()) {
            topicResult = PlaceFacts.TopicResult.AT_NEAREST;
        } else {
            // The nearest has nothing about the topic: try the other branches, nearest first, and stop at the first
            // one that has something (decision vii: "nearest 1 km has no biryani reviews, another 5 km away has").
            topicResult = PlaceFacts.TopicResult.NOT_FOUND;
            for (int i = 1; i < branches.size(); i++) {
                PlaceFacts.Branch other = branchFacts(branches.get(i), statsByPlaceId, topicVector, lookingFor);
                if (other.topicFound()) {
                    topicResult = PlaceFacts.TopicResult.AT_OTHER_BRANCH;
                    topicBranch = other;
                    break;
                }
            }
        }

        log.debug("place facts \"{}\" / \"{}\": {} branches, {}", placeName, lookingFor, branches.size(), topicResult);
        return Optional.of(new PlaceFacts(
                placeName, lookingFor, topicResult, chain, nearestFacts, topicBranch, DISTANCE_NOTE));
    }

    // One branch's facts: its ratings plus what its reviews say about the topic.
    private PlaceFacts.Branch branchFacts(BranchFinder.Branch branch, Map<Long, PlaceRatingStats> statsByPlaceId,
                                         float[] topicVector, String lookingFor) {
        Long placeId = branch.place().getId();
        TopicSearch.Result topic = topicSearch.search(placeId, topicVector, lookingFor);
        return RatingMath.branch(branch, statsByPlaceId.get(placeId), topic.dishes(), topic.reviews());
    }

    // The topic's vector, made like the reviews' (same model, normalised by the client).
    private float[] embed(String text) {
        try {
            return ollamaClient.embed(text);
        } catch (RuntimeException e) {
            // Call 2 needs the same Ollama, so without it there is no answer anyway: an honest 503 (user decision
            // 2026-12-04), not a 500.
            log.warn("place facts: embedding the topic failed: {}", e.toString());
            throw ApiException.serviceUnavailable("The assistant is not available right now. Please try again later.");
        }
    }
}
