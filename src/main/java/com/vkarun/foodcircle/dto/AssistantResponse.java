package com.vkarun.foodcircle.dto;

import com.vkarun.foodcircle.assistant.AssistantIntent;
import com.vkarun.foodcircle.assistant.PlaceFacts;

// What GET /api/assistant returns. For now it shows everything behind the answer, so each live run can be checked
// and recorded in llm-test-results.md (user decision 2026-12-04):
//   answer: the text for the user
//   intent: what call 1 understood = the path taken (PLACE or NEARBY, place name, topic, ...)
//   facts:  what Java found and gave to call 2; null when no facts were needed (place not found, NEARBY not built)
public record AssistantResponse(String answer, AssistantIntent intent, PlaceFacts facts) {
}
