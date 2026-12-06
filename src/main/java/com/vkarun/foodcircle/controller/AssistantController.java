package com.vkarun.foodcircle.controller;

import com.vkarun.foodcircle.assistant.AssistantService;
import com.vkarun.foodcircle.dto.AssistantResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// The assistant (D41). A GET for now (user decision 2026-12-04): public like every GET (SecurityConfig), so it can be
// tried without logging in while JWT is on hold. Each request costs call 1 + 1 embedding, plus call 2 on the PLACE
// path when there are reviews to summarise (NEARBY never makes call 2).
@Tag(name = "Assistant")
@RestController
public class AssistantController {

    private final AssistantService assistantService;

    public AssistantController(AssistantService assistantService) {
        this.assistantService = assistantService;
    }

    @Operation(summary = "Ask a question about a food place or about places nearby",
            description = "e.g. \"Is Paradise's biryani good?\" or \"best coffee near me within 3 km\", with your "
                    + "location. Returns the answer plus what the assistant understood and the facts it used "
                    + "(placeFacts or nearbyFacts). Distances are straight-line. Needs Ollama running locally; 503 if "
                    + "it is not available.")
    @GetMapping("/api/assistant")
    public AssistantResponse ask(
            // 200 characters: enough for a real question, and nobody can send a whole essay to the model.
            @RequestParam @NotBlank @Size(max = 200) String question,
            @RequestParam @DecimalMin("-90") @DecimalMax("90") double lat,
            @RequestParam @DecimalMin("-180") @DecimalMax("180") double lng) {
        return assistantService.ask(question, lat, lng);
    }
}
