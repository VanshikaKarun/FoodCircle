package com.vkarun.foodcircle.dto;

import com.vkarun.foodcircle.assistant.AssistantIntent;
import com.vkarun.foodcircle.assistant.NearbyFacts;
import com.vkarun.foodcircle.assistant.PlaceFacts;

// What GET /api/assistant returns. For now it shows everything behind the answer, so each live run can be checked
// and recorded in llm-test-results.md (user decision 2026-12-04):
//   answer:      the text for the user
//   intent:      what call 1 understood = the path taken (PLACE or NEARBY, place name, topic, aspect, ...)
//   placeFacts:  PLACE path only: what Java found; null on NEARBY and when the place was not found
//   nearbyFacts: NEARBY path only: what Java found; null on PLACE
// One field per path (user decision 2026-12-06), so each has its own clear type.
public record AssistantResponse(String answer, AssistantIntent intent, PlaceFacts placeFacts, NearbyFacts nearbyFacts) {
}
