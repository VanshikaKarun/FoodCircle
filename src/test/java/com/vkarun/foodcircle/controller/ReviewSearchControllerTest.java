package com.vkarun.foodcircle.controller;

import com.vkarun.foodcircle.common.ApiException;
import com.vkarun.foodcircle.common.SecurityConfig;
import com.vkarun.foodcircle.dto.ReviewResponse;
import com.vkarun.foodcircle.dto.ReviewSearchResult;
import com.vkarun.foodcircle.service.ReviewSearchService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ReviewSearchController.class)
@Import(SecurityConfig.class)
class ReviewSearchControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private ReviewSearchService searchService;

    // No token on purpose: search is public.
    @Test
    void search_withoutAToken_returnsTheResults_withTheDefaultLimit() throws Exception {
        given(searchService.search("quiet coffee", 10)).willReturn(List.of(new ReviewSearchResult(0.71,
                new ReviewResponse(1L, 3L, "asha", 5L, "Cafe X", 4, 5, new BigDecimal("4.5"), "calm place", Instant.now(),
                        List.of()))));

        mockMvc.perform(get("/api/reviews/search").param("q", "quiet coffee"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].similarity").value(0.71))
                .andExpect(jsonPath("$[0].review.placeName").value("Cafe X"));
        verify(searchService).search("quiet coffee", 10);
    }

    @Test
    void badParameters_return400() throws Exception {
        mockMvc.perform(get("/api/reviews/search")).andExpect(status().isBadRequest());                        // no q
        mockMvc.perform(get("/api/reviews/search").param("q", "   ")).andExpect(status().isBadRequest());       // blank q
        mockMvc.perform(get("/api/reviews/search").param("q", "x".repeat(201))).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/reviews/search").param("q", "tea").param("limit", "0")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/reviews/search").param("q", "tea").param("limit", "51")).andExpect(status().isBadRequest());
    }

    @Test
    void ollamaDown_returns503AsAProblemDocument() throws Exception {
        given(searchService.search(anyString(), anyInt()))
                .willThrow(ApiException.serviceUnavailable("This feature is not available right now. Please try again later."));

        mockMvc.perform(get("/api/reviews/search").param("q", "tea"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("This feature is not available right now. Please try again later."));
    }
}
