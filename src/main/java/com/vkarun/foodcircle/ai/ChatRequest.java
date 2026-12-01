package com.vkarun.foodcircle.ai;

import java.util.List;

// Body of POST /v1/chat/completions (Ollama's OpenAI-compatible endpoint). Jackson writes it as:
// {"model": "llama3.2:3b", "messages": [{"role": "system", "content": "..."}, {"role": "user", "content": "..."}],
//  "temperature": 0, "stream": false}
public record ChatRequest(String model, List<Message> messages, double temperature, boolean stream) {

    // One turn of the conversation: who says it (system / user / assistant) and the text.
    public record Message(String role, String content) {
    }
}
