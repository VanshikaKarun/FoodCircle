package com.vkarun.foodcircle.assistant;

import com.vkarun.foodcircle.ai.OllamaClient;
import com.vkarun.foodcircle.common.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

// Assistant call 2 on the PLACE path (D41): the question + PlaceFacts -> the answer text.
// The model gets the rules (Prompts.PLACE_ANSWER) and one user message with the question and the facts as JSON.
@Component
public class PlaceAnswerWriter {

    private static final Logger log = LoggerFactory.getLogger(PlaceAnswerWriter.class);

    private final OllamaClient ollamaClient;
    private final JsonMapper jsonMapper;

    public PlaceAnswerWriter(OllamaClient ollamaClient, JsonMapper jsonMapper) {
        this.ollamaClient = ollamaClient;
        this.jsonMapper = jsonMapper;
    }

    public String write(String question, PlaceFacts facts) {
        String message = userMessage(question, facts);
        try {
            return ollamaClient.chat(Prompts.PLACE_ANSWER, message).strip();
        } catch (RuntimeException e) {
            // Ollama down or too slow: no answer is possible, so an honest 503 (user decision 2026-12-04), as for
            // the embedding step.
            log.warn("assistant call 2 failed: {}", e.toString());
            throw ApiException.serviceUnavailable("The assistant is not available right now. Please try again later.");
        }
    }

    // What the model reads, e.g.
    //   QUESTION: Is Paradise's biryani good?
    //   FACTS: {"askedName":"Paradise","lookingFor":"biryani","topicResult":"AT_NEAREST",...}
    // Package-private so the test can check it without calling a model.
    String userMessage(String question, PlaceFacts facts) {
        return "QUESTION: " + question.strip() + "\nFACTS: " + jsonMapper.writeValueAsString(facts);
    }
}
