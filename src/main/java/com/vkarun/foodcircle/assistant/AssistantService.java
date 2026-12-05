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
// NEARBY is not built yet: such questions get a fixed reply for now (user decision 2026-12-04).
@Service
public class AssistantService {

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);

    static final String NEARBY_NOT_READY =
            "For now I can only answer questions about one specific place, like \"Is Paradise's biryani good?\".";

    private final IntentParser intentParser;
    private final PlaceFactsService placeFactsService;
    private final PlaceAnswerWriter placeAnswerWriter;

    public AssistantService(IntentParser intentParser, PlaceFactsService placeFactsService,
                            PlaceAnswerWriter placeAnswerWriter) {
        this.intentParser = intentParser;
        this.placeFactsService = placeFactsService;
        this.placeAnswerWriter = placeAnswerWriter;
    }

    public AssistantResponse ask(String question, double latitude, double longitude) {
        // Call 1: never throws; if the model fails it returns a default NEARBY intent.
        AssistantIntent intent = intentParser.understand(question);

        if (intent.type() == AssistantIntent.Type.NEARBY) {
            return new AssistantResponse(NEARBY_NOT_READY, intent, null);
        }

        // PLACE: collect the facts. Empty = no place with that name, answered without calling the model again.
        Optional<PlaceFacts> facts = placeFactsService.build(intent.placeName(), intent.lookingFor(), latitude, longitude);
        if (facts.isEmpty()) {
            String notFound = "I couldn't find a place called \"" + intent.placeName() + "\" in Hyderabad.";
            return new AssistantResponse(notFound, intent, null);
        }

        // Java writes the numbers, call 2 summarises the reviews (skipped when there is nothing to summarise).
        String answer = placeAnswerWriter.write(facts.get());
        log.debug("assistant PLACE \"{}\" / \"{}\" -> {}", intent.placeName(), intent.lookingFor(), facts.get().topicResult());
        return new AssistantResponse(answer, intent, facts.get());
    }
}
