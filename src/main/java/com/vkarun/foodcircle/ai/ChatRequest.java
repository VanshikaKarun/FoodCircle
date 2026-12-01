package com.vkarun.foodcircle.ai;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

// Body of POST /v1/chat/completions (Ollama's OpenAI-compatible endpoint). Jackson writes it as:
// {"model": "llama3.2:3b", "messages": [{"role": "system", "content": "..."}, {"role": "user", "content": "..."}],
//  "temperature": 0, "stream": false,
//  "response_format": {"type": "json_schema", "json_schema": {"name": "...", "schema": {...}}}}   <- only with a schema
public record ChatRequest(
        String model,
        List<Message> messages,
        double temperature,
        boolean stream,
        // null = free text answer, and the field is left out of the JSON entirely (NON_NULL).
        @JsonProperty("response_format") @JsonInclude(JsonInclude.Include.NON_NULL) ResponseFormat responseFormat) {

    // One turn of the conversation: who says it (system / user / assistant) and the text.
    public record Message(String role, String content) {
    }

    // "The reply must be JSON matching this schema" (JSON schema mode, user decision 2026-12-02).
    public record ResponseFormat(String type, @JsonProperty("json_schema") JsonSchema jsonSchema) {

        public static ResponseFormat of(String name, Map<String, Object> schema) {
            return new ResponseFormat("json_schema", new JsonSchema(name, schema));
        }
    }

    // name = a label for the schema (required by the OpenAI format); schema = the JSON Schema itself.
    public record JsonSchema(String name, Map<String, Object> schema) {
    }
}
