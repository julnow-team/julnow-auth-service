package com.julnow.auth.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.julnow.auth.service.service.OtpSender;

// Which paths open without a login, and that the other paths next to them stay closed
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PublicPathsTest {

    private static final List<String> PUBLIC_PATHS = List.of(
            "/api/auth/register",
            "/api/auth/otp/verify",
            "/api/auth/otp/resend",
            "/api/auth/login",
            "/api/admin/auth/login",
            "/api/admin/auth/mfa",
            "/api/admin/auth/mfa/resend");

    private static final List<String> PROTECTED_PATHS = List.of(
            "/api/auth/upgrade-to-owner",
            "/api/auth/me",
            "/api/auth/anything",
            "/api/auth/otp/anything",
            "/api/auth/register/anything",
            "/api/auth/login/anything",
            "/api/admin/auth/anything");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OtpSender otpSender;

    // An empty object gets 400 from the validation, so the request passed the login check
    @Test
    void publicPathsOpenWithoutHeaders() throws Exception {
        for (String path : PUBLIC_PATHS) {
            mockMvc.perform(emptyPost(path)).andExpect(status().isBadRequest());
        }
    }

    @Test
    void publicPathsOpenWithGarbageHeaders() throws Exception {
        for (String path : PUBLIC_PATHS) {
            mockMvc.perform(garbageHeaders(emptyPost(path))).andExpect(status().isBadRequest());
        }
    }

    @Test
    void healthIsOpen() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void otherPathsNeedLogin() throws Exception {
        for (String path : PROTECTED_PATHS) {
            mockMvc.perform(emptyPost(path))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
            mockMvc.perform(garbageHeaders(emptyPost(path))).andExpect(status().isUnauthorized());
        }
    }

    private static MockHttpServletRequestBuilder emptyPost(String path) {
        return post(path).contentType(MediaType.APPLICATION_JSON).content("{}");
    }

    private static MockHttpServletRequestBuilder garbageHeaders(MockHttpServletRequestBuilder request) {
        return request
                .header("X-User-Id", "-1")
                .header("X-User-Role", " ")
                .header("X-User-Permissions", ",,")
                .header(HttpHeaders.AUTHORIZATION, "Bearer garbage");
    }
}
