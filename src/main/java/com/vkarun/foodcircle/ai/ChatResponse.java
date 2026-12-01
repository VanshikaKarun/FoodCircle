package com.vkarun.foodcircle.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

// Answer of POST /v1/chat/completions, Ollama's OpenAI-compatible endpoint.
// Shape (seen on the real Ollama 2026-12-02, question "Say hi in two words."):
// {"id":"chatcmpl-710","object":"chat.completion","created":1796155582,"model":"llama3.2:3b",
//  "system_fingerprint":"fp_ollama",
//  "choices":[{"index":0,"message":{"role":"assistant","content":"Hello there."},"finish_reason":"stop"}],
//  "usage":{"prompt_tokens":31,"prompt_tokens_details":{"cached_tokens":0},"completion_tokens":4,"total_tokens":35}}
// Only the fields we use; id, object, created, system_fingerprint are skipped.
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChatResponse(
        // Possible answers. Ollama always gives one (it does not support OpenAI's "n" for several).
        List<Choice> choices,
        // The model that answered.
        String model,
        // Token counts: how long the prompt and the answer were.
        Usage usage) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Choice(
            // The model's reply: role "assistant" and the text.
            Message message,
            // Why it stopped: "stop" = finished normally, "length" = cut off at the token limit.
            @JsonProperty("finish_reason") String finishReason) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Message(String role, String content) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Usage(
            @JsonProperty("prompt_tokens") int promptTokens,          // our messages, incl. the chat template around them
            @JsonProperty("completion_tokens") int completionTokens,  // the answer
            @JsonProperty("total_tokens") int totalTokens) {
    }
}
