package com.julnow.auth.common;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new FakeController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void apiExceptionKeepsCodeAndAttemptsLeft() throws Exception {
        mockMvc.perform(get("/test/invalid"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MFA_INVALID"))
                .andExpect(jsonPath("$.attemptsLeft").value(3));
    }

    @Test
    void tooManyRequestsHasRetryAfterHeader() throws Exception {
        mockMvc.perform(get("/test/slow-down"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "42"))
                .andExpect(jsonPath("$.attemptsLeft").doesNotExist());
    }

    @Test
    void unknownErrorIsHiddenAs500() throws Exception {
        mockMvc.perform(get("/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.detail").value("Something went wrong"));
    }

    @Test
    void wrongParameterTypeIs400() throws Exception {
        mockMvc.perform(get("/test/number").param("page", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.detail").value("page: has a wrong type"));
    }

    @RestController
    static class FakeController {

        @GetMapping("/test/number")
        String number(@RequestParam int page) {
            return "ok";
        }

        @GetMapping("/test/invalid")
        String invalid() {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "MFA_INVALID", "Wrong code", 3, null);
        }

        @GetMapping("/test/slow-down")
        String slowDown() {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "MFA_RESEND_TOO_SOON", "Wait a bit", null, 42);
        }

        @GetMapping("/test/boom")
        String boom() {
            throw new IllegalStateException("secret internal detail");
        }
    }
}
