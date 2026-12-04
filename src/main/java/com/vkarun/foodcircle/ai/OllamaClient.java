package com.vkarun.foodcircle.ai;

import com.vkarun.foodcircle.common.AppConstants;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

// Talks to Ollama over plain HTTP (D41). Knows Ollama's JSON, nothing about places or reviews.
// URL, models and timeout come from AppConstants.Ollama.
@Component
public class OllamaClient {

    private final RestClient restClient;

    public OllamaClient() {
        // How long to wait: to connect, and for the answer. After that the call throws instead of hanging.
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(AppConstants.Ollama.TIMEOUT);
        requestFactory.setReadTimeout(AppConstants.Ollama.TIMEOUT);

        this.restClient = RestClient.builder()
                .baseUrl(AppConstants.Ollama.BASE_URL)          // http://localhost:11434
                .requestFactory(requestFactory)
                .build();
    }

    // Turns one text into its vector (768 numbers for nomic-embed-text), normalised to length 1.
    // Normalising here, in the one place every vector comes from, guarantees that stored review vectors and question
    // vectors always get the same treatment (decision d; user decision 2026-12-04 to keep it in one place).
    // Failures are not caught: each caller decides (the backfill stops, the web features answer 503).
    public float[] embed(String text) {
        EmbedResponse response = restClient.post()
                .uri("/v1/embeddings")                                                // OpenAI-compatible endpoint
                .body(new EmbedRequest(AppConstants.Ollama.EMBEDDING_MODEL, text))   // sent as JSON
                .retrieve()                                                           // a 4xx/5xx from Ollama throws here
                .body(EmbedResponse.class);                                           // JSON -> record

        if (response == null || response.data() == null || response.data().isEmpty()
                || response.data().get(0).embedding() == null) {
            throw new IllegalStateException("Ollama returned no embedding");
        }
        return VectorMath.normalise(response.data().get(0).embedding());   // one text in, so exactly one vector out
    }

    // Asks the chat model one question: standing instructions (system) + the question (user). Returns the reply text.
    // Temperature 0 = same input, (nearly) same answer. No memory: every call stands alone.
    public String chat(String systemPrompt, String userMessage) {
        return sendChat(systemPrompt, userMessage, null);   // null = free text, no schema
    }

    // Same, but the reply must be JSON matching `schema` (Ollama enforces the shape, not the values).
    // Returns the JSON as text; the caller turns it into its own record.
    public String chatJson(String systemPrompt, String userMessage, String schemaName, Map<String, Object> schema) {
        return sendChat(systemPrompt, userMessage, ChatRequest.ResponseFormat.of(schemaName, schema));
    }

    private String sendChat(String systemPrompt, String userMessage, ChatRequest.ResponseFormat responseFormat) {
        ChatRequest request = new ChatRequest(
                AppConstants.Ollama.CHAT_MODEL,
                List.of(new ChatRequest.Message("system", systemPrompt),
                        new ChatRequest.Message("user", userMessage)),
                0,                 // temperature
                false,             // stream: one complete answer, not word by word
                responseFormat);   // null = left out of the JSON

        ChatResponse response = restClient.post()
                .uri("/v1/chat/completions")
                .body(request)
                .retrieve()
                .body(ChatResponse.class);

        if (response == null || response.choices() == null || response.choices().isEmpty()
                || response.choices().get(0).message() == null || response.choices().get(0).message().content() == null) {
            throw new IllegalStateException("Ollama returned no chat answer");
        }
        return response.choices().get(0).message().content();   // Ollama always returns exactly one choice
    }
}
