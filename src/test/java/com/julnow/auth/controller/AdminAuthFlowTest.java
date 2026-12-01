package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.julnow.auth.service.service.OtpSender;

import com.jayway.jsonpath.JsonPath;

// Full login flow against the local Postgres. No test transaction, so the saved tries are really committed
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminAuthFlowTest {

    private static final String PASSWORD = "Admin@123";
    private static final String EMAIL = "flow.admin@flow.test";

    @TestConfiguration
    static class ClockTestConfig {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MutableClock clock;

    @MockitoBean
    private OtpSender otpSender;

    @Value("${julnow.jwt.secret}")
    private String jwtSecret;

    @BeforeEach
    void setUp() {
        clock.reset();
        deleteTestUsers();
        insertAdmin("Flow.Admin", EMAIL, "MODERATOR");
    }

    @AfterEach
    void tearDown() {
        deleteTestUsers();
    }

    @Test
    void usernameInAnyCaseLogsIn() throws Exception {
        for (String login : List.of("flow.admin", "Flow.Admin", "FLOW.ADMIN")) {
            login(login, PASSWORD)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.mfaToken").isString())
                    .andExpect(jsonPath("$.expiresIn").value(300))
                    .andExpect(jsonPath("$.resendAfter").value(60));
        }
    }

    @Test
    void emailInAnyCaseLogsIn() throws Exception {
        login("FLOW.ADMIN@FLOW.TEST", PASSWORD).andExpect(status().isOk());
        login(" flow.admin@flow.test ", PASSWORD).andExpect(status().isOk());
    }

    @Test
    void passwordIsCaseSensitive() throws Exception {
        expectError(login("flow.admin", "admin@123"), 401, "LOGIN_INVALID");
    }

    @Test
    void unknownLoginAndNonAdminGetTheSameAnswer() throws Exception {
        jdbc.update("insert into users (full_name, email, password_hash, role) values ('Tenant', ?, ?, 'TENANT')",
                "flow.tenant@flow.test", passwordEncoder.encode(PASSWORD));

        expectError(login("nobody", PASSWORD), 401, "LOGIN_INVALID");
        expectError(login("nobody@flow.test", PASSWORD), 401, "LOGIN_INVALID");
        expectError(login("flow.tenant@flow.test", PASSWORD), 401, "LOGIN_INVALID");
    }

    @Test
    void suspendedAdminGets403OnlyWithTheRightPassword() throws Exception {
        jdbc.update("update users set status = 'SUSPENDED' where email = ?", EMAIL);

        expectError(login("flow.admin", PASSWORD), 403, "ACCOUNT_SUSPENDED");
        expectError(login("flow.admin", "wrong-password"), 401, "LOGIN_INVALID");
    }

    @Test
    void deletedAdminIsLoginInvalid() throws Exception {
        jdbc.update("update users set status = 'DELETED' where email = ?", EMAIL);

        expectError(login("flow.admin", PASSWORD), 401, "LOGIN_INVALID");
    }

    @Test
    void expiredAdminGets403() throws Exception {
        jdbc.update("update users set account_expires_at = ? where email = ?",
                Timestamp.from(Instant.now().minus(Duration.ofDays(1))), EMAIL);

        expectError(login("flow.admin", PASSWORD), 403, "ACCOUNT_EXPIRED");
    }

    @Test
    void rightCodeGivesTokenAndAdmin() throws Exception {
        String mfaToken = startLogin();

        String body = mfa(mfaToken, lastCode())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.admin.fullName").value("Flow Test"))
                .andExpect(jsonPath("$.admin.username").value("Flow.Admin"))
                .andExpect(jsonPath("$.admin.roleCode").value("MODERATOR"))
                .andExpect(jsonPath("$.admin.roleName").value("Moderator"))
                .andExpect(jsonPath("$.admin.permissions.length()").value(5))
                .andReturn().getResponse().getContentAsString();

        Jwt jwt = decode(JsonPath.read(body, "$.accessToken"));
        assertEquals("ADMIN", jwt.getClaimAsString("role"));
        assertEquals("MODERATOR", jwt.getClaimAsString("adminRole"));
        // Same order as the permissions in the response
        assertEquals(List.of("OVERVIEW_VIEW", "USERS_VIEW", "LISTINGS_VIEW", "LISTINGS_MODERATE", "REPORTS_MANAGE"),
                jwt.getClaimAsStringList("perms"));
        assertNotNull(jdbc.queryForObject("select last_login_at from users where email = ?", Timestamp.class, EMAIL));
    }

    @Test
    void codeWorksOnlyOnce() throws Exception {
        String mfaToken = startLogin();
        String code = lastCode();

        mfa(mfaToken, code).andExpect(status().isOk());
        expectError(mfa(mfaToken, code), 401, "MFA_EXPIRED");
    }

    @Test
    void fifthWrongCodeLocksAndTriesAreSaved() throws Exception {
        String mfaToken = startLogin();
        String code = lastCode();
        String wrong = code.equals("000000") ? "111111" : "000000";

        for (int left = 4; left >= 1; left--) {
            expectError(mfa(mfaToken, wrong), 401, "MFA_INVALID")
                    .andExpect(jsonPath("$.attemptsLeft").value(left));
        }
        expectError(mfa(mfaToken, wrong), 401, "MFA_LOCKED");
        // Even the right code is dead now
        expectError(mfa(mfaToken, code), 401, "MFA_LOCKED");

        Integer attempts = jdbc.queryForObject(
                "select attempts from otp_codes o join users u on u.id = o.user_id where u.email = ?",
                Integer.class, EMAIL);
        assertEquals(5, attempts);
    }

    @Test
    void codeExpiresAfterFiveMinutes() throws Exception {
        String mfaToken = startLogin();
        String code = lastCode();

        clock.plus(Duration.ofMinutes(5));

        expectError(mfa(mfaToken, code), 401, "MFA_EXPIRED");
        expectError(resend(mfaToken), 401, "MFA_EXPIRED");
    }

    @Test
    void unknownMfaTokenIsExpired() throws Exception {
        expectError(mfa("not-a-real-token", "123456"), 401, "MFA_EXPIRED");
    }

    @Test
    void resendTooSoonGives429WithRetryAfter() throws Exception {
        String mfaToken = startLogin();

        clock.plus(Duration.ofSeconds(20));

        expectError(resend(mfaToken), 429, "MFA_RESEND_TOO_SOON")
                .andExpect(header().string("Retry-After", "40"));
    }

    @Test
    void resendGivesANewCodeAndUnlocks() throws Exception {
        String mfaToken = startLogin();
        String oldCode = lastCode();
        String wrong = oldCode.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 5; i++) {
            mfa(mfaToken, wrong);
        }

        clock.plus(Duration.ofSeconds(60));
        resend(mfaToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresIn").value(300))
                .andExpect(jsonPath("$.resendAfter").value(60));
        String newCode = lastCode();

        // The new code has its own 5 minutes and 5 tries
        clock.plus(Duration.ofMinutes(4));
        if (!newCode.equals(oldCode)) {
            expectError(mfa(mfaToken, oldCode), 401, "MFA_INVALID").andExpect(jsonPath("$.attemptsLeft").value(4));
        }
        mfa(mfaToken, newCode).andExpect(status().isOk());
    }

    @Test
    void suspendedAtMfaStepGets403() throws Exception {
        String mfaToken = startLogin();
        jdbc.update("update users set status = 'SUSPENDED' where email = ?", EMAIL);

        expectError(mfa(mfaToken, lastCode()), 403, "ACCOUNT_SUSPENDED");
    }

    @Test
    void expiredAtMfaStepGets403() throws Exception {
        String mfaToken = startLogin();
        jdbc.update("update users set account_expires_at = ? where email = ?",
                Timestamp.from(Instant.now().minus(Duration.ofMinutes(1))), EMAIL);

        expectError(mfa(mfaToken, lastCode()), 403, "ACCOUNT_EXPIRED");
    }

    @Test
    void deletedAtMfaStepIsExpired() throws Exception {
        String mfaToken = startLogin();
        jdbc.update("update users set status = 'DELETED' where email = ?", EMAIL);

        expectError(mfa(mfaToken, lastCode()), 401, "MFA_EXPIRED");
    }

    @Test
    void deletedAtMfaStepIsExpiredEvenWithAWrongCode() throws Exception {
        String mfaToken = startLogin();
        String wrong = lastCode().equals("000000") ? "111111" : "000000";
        jdbc.update("update users set status = 'DELETED' where email = ?", EMAIL);

        expectError(mfa(mfaToken, wrong), 401, "MFA_EXPIRED");
    }

    @Test
    void deletedAccountGetsNoNewCode() throws Exception {
        String mfaToken = startLogin();
        jdbc.update("update users set status = 'DELETED' where email = ?", EMAIL);
        clock.plus(Duration.ofSeconds(60));

        expectError(resend(mfaToken), 401, "MFA_EXPIRED");
    }

    @Test
    void suspendedAccountGetsNoNewCode() throws Exception {
        String mfaToken = startLogin();
        jdbc.update("update users set status = 'SUSPENDED' where email = ?", EMAIL);
        clock.plus(Duration.ofSeconds(60));

        expectError(resend(mfaToken), 403, "ACCOUNT_SUSPENDED");
        // Only the code from the login was sent
        verify(otpSender, times(1)).send(eq(EMAIL), anyString());
    }

    @Test
    void resendAfterTheCodeWasUsedIsExpired() throws Exception {
        String mfaToken = startLogin();
        mfa(mfaToken, lastCode()).andExpect(status().isOk());
        clock.plus(Duration.ofSeconds(60));

        expectError(resend(mfaToken), 401, "MFA_EXPIRED");
    }

    @Test
    void passwordOver72BytesIsLoginInvalid() throws Exception {
        expectError(login("flow.admin", PASSWORD + "x".repeat(70)), 401, "LOGIN_INVALID");
    }

    @Test
    void missingLoginIs400() throws Exception {
        mockMvc.perform(post("/api/admin/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private String startLogin() throws Exception {
        String body = login("flow.admin", PASSWORD).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.mfaToken");
    }

    private String lastCode() {
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(otpSender, atLeastOnce()).send(eq(EMAIL), code.capture());
        return code.getValue();
    }

    private ResultActions login(String login, String password) throws Exception {
        return postJson("/api/admin/auth/login", "{\"login\":\"" + login + "\",\"password\":\"" + password + "\"}");
    }

    private ResultActions mfa(String mfaToken, String code) throws Exception {
        return postJson("/api/admin/auth/mfa", "{\"mfaToken\":\"" + mfaToken + "\",\"code\":\"" + code + "\"}");
    }

    private ResultActions resend(String mfaToken) throws Exception {
        return postJson("/api/admin/auth/mfa/resend", "{\"mfaToken\":\"" + mfaToken + "\"}");
    }

    private ResultActions postJson(String path, String json) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions expectError(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private Jwt decode(String token) {
        return NimbusJwtDecoder
                .withSecretKey(new SecretKeySpec(jwtSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256)
                .build()
                .decode(token);
    }

    private void insertAdmin(String username, String email, String roleCode) {
        jdbc.update("insert into users (full_name, email, password_hash, role, username, admin_role_code) "
                + "values ('Flow Test', ?, ?, 'ADMIN', ?, ?)", email, passwordEncoder.encode(PASSWORD), username, roleCode);
    }

    private void deleteTestUsers() {
        jdbc.update("delete from users where email like '%@flow.test'");
    }
}
