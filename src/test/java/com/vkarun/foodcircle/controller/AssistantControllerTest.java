package com.vkarun.foodcircle.controller;

import com.vkarun.foodcircle.assistant.AssistantIntent;
import com.vkarun.foodcircle.assistant.AssistantService;
import com.vkarun.foodcircle.common.ApiException;
import com.vkarun.foodcircle.common.SecurityConfig;
import com.vkarun.foodcircle.dto.AssistantResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The HTTP layer only: parameters, validation, JSON shape, error shape. The service is a fake.
@WebMvcTest(AssistantController.class)
@Import(SecurityConfig.class)
class AssistantControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private AssistantService assistantService;

    // No token on purpose: the assistant is a public GET for now.
    @Test
    void ask_withoutAToken_returnsAnswerAndIntent() throws Exception {
        AssistantIntent intent = new AssistantIntent(AssistantIntent.Type.PLACE, "Paradise", null, null, "biryani",
                AssistantIntent.Aspect.FOOD);
        given(assistantService.ask("Is Paradise's biryani good?", 17.44, 78.39))
                .willReturn(new AssistantResponse("The biryani is liked.", intent, null, null));

        mockMvc.perform(get("/api/assistant")
                        .param("question", "Is Paradise's biryani good?").param("lat", "17.44").param("lng", "78.39"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("The biryani is liked."))
                .andExpect(jsonPath("$.intent.type").value("PLACE"))
                .andExpect(jsonPath("$.intent.placeName").value("Paradise"));
    }

    @Test
    void badParameters_return400() throws Exception {
        mockMvc.perform(get("/api/assistant").param("lat", "17.4").param("lng", "78.4"))
                .andExpect(status().isBadRequest());                                                       // no question
        mockMvc.perform(get("/api/assistant").param("question", "  ").param("lat", "17.4").param("lng", "78.4"))
                .andExpect(status().isBadRequest());                                                       // blank
        mockMvc.perform(get("/api/assistant").param("question", "x".repeat(201)).param("lat", "17.4").param("lng", "78.4"))
                .andExpect(status().isBadRequest());                                                       // too long
        mockMvc.perform(get("/api/assistant").param("question", "tea").param("lng", "78.4"))
                .andExpect(status().isBadRequest());                                                       // no lat
        mockMvc.perform(get("/api/assistant").param("question", "tea").param("lat", "91").param("lng", "78.4"))
                .andExpect(status().isBadRequest());                                                       // lat out of range
    }

    @Test
    void ollamaDown_returns503AsAProblemDocument() throws Exception {
        given(assistantService.ask(anyString(), anyDouble(), anyDouble()))
                .willThrow(ApiException.serviceUnavailable("The assistant is not available right now. Please try again later."));

        mockMvc.perform(get("/api/assistant").param("question", "tea").param("lat", "17.4").param("lng", "78.4"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }
}
