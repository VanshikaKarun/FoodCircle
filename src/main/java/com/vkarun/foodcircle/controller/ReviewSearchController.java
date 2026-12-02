package com.vkarun.foodcircle.controller;

import com.vkarun.foodcircle.dto.ReviewSearchResult;
import com.vkarun.foodcircle.service.ReviewSearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// Semantic review search (D41). Its own controller because ReviewController's base path is /api/places/{placeId}/reviews.
// Public like every GET (SecurityConfig).
@Tag(name = "Reviews")
@RestController
public class ReviewSearchController {

    private final ReviewSearchService searchService;

    public ReviewSearchController(ReviewSearchService searchService) {
        this.searchService = searchService;
    }

    @Operation(summary = "Search reviews by meaning (semantic search)",
            description = "Reviews whose meaning is closest to q, closest first, with a similarity score "
                    + "(1 = same meaning). Needs Ollama running locally; 503 if it is not available.")
    @GetMapping("/api/reviews/search")
    public List<ReviewSearchResult> search(
            // 200 characters: enough for a real question, and nobody can send a whole essay to the model.
            @RequestParam @NotBlank @Size(max = 200) String q,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int limit) {
        return searchService.search(q, limit);
    }
}
