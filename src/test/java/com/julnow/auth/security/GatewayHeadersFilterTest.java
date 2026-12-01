package com.julnow.auth.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.julnow.auth.service.service.OtpSender;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(GatewayHeadersFilterTest.TestAdminController.class)
class GatewayHeadersFilterTest {

    // Only for this test, until real admin endpoints exist
    @RestController
    static class TestAdminController {

        @GetMapping("/api/admin/test/whoami")
        String whoami(@AuthenticationPrincipal Long userId) {
            return String.valueOf(userId);
        }

        @GetMapping("/api/admin/test/users")
        @PreAuthorize("hasAuthority('USERS_VIEW')")
        String users() {
            return "ok";
        }
    }

    @MockitoBean
    private OtpSender otpSender;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void noHeadersIs401() throws Exception {
        mockMvc.perform(get("/api/admin/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void idWithoutRoleIs401() throws Exception {
        mockMvc.perform(get("/api/admin/me").header("X-User-Id", "5"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void roleWithoutIdIs401() throws Exception {
        mockMvc.perform(get("/api/admin/me").header("X-User-Role", "ADMIN"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void blankRoleIs401() throws Exception {
        mockMvc.perform(get("/api/admin/me").header("X-User-Id", "5").header("X-User-Role", " "))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void zeroIdIs401() throws Exception {
        mockMvc.perform(get("/api/admin/me").header("X-User-Id", "0").header("X-User-Role", "ADMIN"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void idThatIsNotANumberIs401() throws Exception {
        mockMvc.perform(get("/api/admin/me").header("X-User-Id", "abc").header("X-User-Role", "ADMIN"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tenantHeadersAre403() throws Exception {
        mockMvc.perform(get("/api/admin/me").header("X-User-Id", "5").header("X-User-Role", "TENANT"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void adminHeadersPassAndGiveTheUserId() throws Exception {
        mockMvc.perform(get("/api/admin/test/whoami").header("X-User-Id", "5").header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(content().string("5"));
    }

    @Test
    void permissionFromHeaderPassesPreAuthorize() throws Exception {
        mockMvc.perform(get("/api/admin/test/users")
                        .header("X-User-Id", "5")
                        .header("X-User-Role", "ADMIN")
                        .header("X-User-Permissions", "OVERVIEW_VIEW,USERS_VIEW"))
                .andExpect(status().isOk());
    }

    @Test
    void missingPermissionIs403() throws Exception {
        mockMvc.perform(get("/api/admin/test/users")
                        .header("X-User-Id", "5")
                        .header("X-User-Role", "ADMIN")
                        .header("X-User-Permissions", "OVERVIEW_VIEW"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void loginPathsStayOpen() throws Exception {
        // Reaches the controller: GET is the wrong method, so 405 and not 401
        for (String path : List.of("/api/admin/auth/login", "/api/admin/auth/mfa", "/api/admin/auth/mfa/resend")) {
            mockMvc.perform(get(path))
                    .andExpect(status().isMethodNotAllowed());
        }
    }
}
