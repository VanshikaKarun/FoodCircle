package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.dto.AssistantResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Optional;

// The assistant (D41), start to end:
//   call 1 (IntentParser)          question -> intent: which path, which place, which topic
//   PLACE path (PlaceFactsService)  Java collects the facts
//   PlaceAnswerWriter               Java writes the number sentences, call 2 adds a short review summary
//   NEARBY path (NearbyFactsService) Java finds and ranks the places, NearbySentences writes the whole answer
//                                    (no call 2 on this path, user decision 2026-12-06)
@Service
public class AssistantService {

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);

    private final IntentParser intentParser;
    private final PlaceFactsService placeFactsService;
    private final PlaceAnswerWriter placeAnswerWriter;
    private final NearbyFactsService nearbyFactsService;

    public AssistantService(IntentParser intentParser, PlaceFactsService placeFactsService,
                            PlaceAnswerWriter placeAnswerWriter, NearbyFactsService nearbyFactsService) {
        this.intentParser = intentParser;
        this.placeFactsService = placeFactsService;
        this.placeAnswerWriter = placeAnswerWriter;
        this.nearbyFactsService = nearbyFactsService;
    }

    public AssistantResponse ask(String question, double latitude, double longitude) {
        // Call 1: never throws; if the model fails it returns a default NEARBY intent.
        AssistantIntent intent = intentParser.understand(question);

        // NEARBY: Java finds, ranks and writes; no second model call.
        if (intent.type() == AssistantIntent.Type.NEARBY) {
            NearbyFacts nearby = nearbyFactsService.build(intent, latitude, longitude);
            log.debug("assistant NEARBY \"{}\" -> {} places", intent.lookingFor(), nearby.places().size());
            return new AssistantResponse(NearbySentences.write(nearby), intent, null, nearby);
        }

        // PLACE: collect the facts. Empty = no place with that name, answered without calling the model again.
        Optional<PlaceFacts> facts = placeFactsService.build(intent.placeName(), intent.lookingFor(), latitude, longitude);
        if (facts.isEmpty()) {
            String notFound = "I couldn't find a place called \"" + intent.placeName() + "\" in Hyderabad.";
            return new AssistantResponse(notFound, intent, null, null);
        }

        // Java writes the numbers, call 2 summarises the reviews (skipped when there is nothing to summarise).
        String answer = placeAnswerWriter.write(facts.get());
        log.debug("assistant PLACE \"{}\" / \"{}\" -> {}", intent.placeName(), intent.lookingFor(), facts.get().topicResult());
        return new AssistantResponse(answer, intent, facts.get(), null);
    }
}
