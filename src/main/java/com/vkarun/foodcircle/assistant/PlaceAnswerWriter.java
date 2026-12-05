package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.ai.OllamaClient;
import com.vkarun.foodcircle.common.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

// The PLACE answer, option 3 (user decision 2026-12-06):
//   Java writes every sentence with a number (FactSentences),
//   call 2 adds 1-2 sentences summarising the on-topic review texts (Prompts.PLACE_REVIEW_SUMMARY).
// With no review texts to summarise (NOT_FOUND, or a topic found only through a dish name) call 2 is skipped.
@Component
public class PlaceAnswerWriter {

    private static final Logger log = LoggerFactory.getLogger(PlaceAnswerWriter.class);

    private final OllamaClient ollamaClient;

    public PlaceAnswerWriter(OllamaClient ollamaClient) {
        this.ollamaClient = ollamaClient;
    }

    public String write(PlaceFacts facts) {
        String sentences = FactSentences.write(facts);

        List<PlaceFacts.TopicReview> reviews = reviewsToSummarise(facts);
        if (reviews.isEmpty()) {
            return sentences;
        }

        try {
            String summary = ollamaClient.chat(Prompts.PLACE_REVIEW_SUMMARY, userMessage(facts.lookingFor(), reviews));
            return sentences + " " + summary.strip();
        } catch (RuntimeException e) {
            // Ollama down or too slow: an honest 503 (user decision 2026-12-04), as for the embedding step.
            log.warn("assistant call 2 failed: {}", e.toString());
            throw ApiException.serviceUnavailable("The assistant is not available right now. Please try again later.");
        }
    }

    // The reviews of the branch the answer talks about: the nearest one, or the other branch that has the topic.
    static List<PlaceFacts.TopicReview> reviewsToSummarise(PlaceFacts facts) {
        return switch (facts.topicResult()) {
            case AT_NEAREST -> facts.nearestBranch().topicReviews();
            case AT_OTHER_BRANCH -> facts.topicBranch().topicReviews();
            case NOT_FOUND -> List.of();
        };
    }

    // What the model reads, e.g.
    //   TOPIC: biryani
    //   REVIEWS:
    //   - Best biryani in town, but we waited 40 minutes
    //   - ...
    // Line breaks inside a review become spaces, so every review stays on its own line.
    static String userMessage(String topic, List<PlaceFacts.TopicReview> reviews) {
        StringBuilder message = new StringBuilder("TOPIC: " + topic + "\nREVIEWS:\n");
        for (PlaceFacts.TopicReview review : reviews) {
            message.append("- ").append(review.text().replaceAll("\\s+", " ").strip()).append("\n");
        }
        return message.toString();
    }
}
