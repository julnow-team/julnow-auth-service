package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

import com.jayway.jsonpath.JsonPath;
import com.julnow.auth.service.service.OtpSender;

// POST /api/auth/login against the local Postgres
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserLoginTest {

    private static final String EMAIL = "dara@login.test";
    private static final String PHONE = "+85510000021";
    private static final String PASSWORD = "Secret@123";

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

    private Long userId;

    @BeforeEach
    void setUp() {
        clock.reset();
        deleteTestUsers();
        jdbc.update("insert into users (full_name, email, phone, password_hash, email_verified) "
                + "values ('Sok Dara', ?, ?, ?, true)", EMAIL, PHONE, passwordEncoder.encode(PASSWORD));
        userId = jdbc.queryForObject("select id from users where email = ?", Long.class, EMAIL);
    }

    @AfterEach
    void tearDown() {
        deleteTestUsers();
    }

    @Test
    void emailOrPhoneLogsIn() throws Exception {
        for (String login : List.of(EMAIL, " Dara@LOGIN.test ", "010000021", PHONE, " 010000021 ")) {
            Jwt jwt = loginToken(login);
            assertEquals(String.valueOf(userId), jwt.getSubject());
            assertEquals("TENANT", jwt.getClaimAsString("role"));
            assertEquals(60, ChronoUnit.MINUTES.between(jwt.getIssuedAt(), jwt.getExpiresAt()));
        }
        assertEquals(clock.instant().truncatedTo(ChronoUnit.MILLIS), lastLogin().toInstant().truncatedTo(ChronoUnit.MILLIS));
    }

    @Test
    void ownerGetsAnOwnerToken() throws Exception {
        update("role = 'OWNER'");

        assertEquals("OWNER", loginToken(EMAIL).getClaimAsString("role"));
    }

    @Test
    void wrongLoginAlwaysGivesTheSameError() throws Exception {
        Set<String> bodies = new HashSet<>();
        for (String login : List.of("nobody@login.test", "010000022", "Sok Dara", "012", "@")) {
            bodies.add(loginInvalid(login, PASSWORD));
        }
        bodies.add(loginInvalid(EMAIL, "Wrong@123"));
        bodies.add(loginInvalid(PHONE, "Wrong@123"));
        // BCrypt reads 72 bytes, this is 75
        bodies.add(loginInvalid(EMAIL, "\u1780".repeat(25)));

        update("status = 'DELETED'");
        bodies.add(loginInvalid(EMAIL, PASSWORD));

        // With the right password too, an admin needs the MFA code
        update("status = 'ACTIVE', role = 'ADMIN', username = 'login.admin', admin_role_code = 'SUPPORT'");
        bodies.add(loginInvalid(EMAIL, PASSWORD));
        bodies.add(loginInvalid(PHONE, PASSWORD));
        bodies.add(loginInvalid("login.admin", PASSWORD));
        update("status = 'SUSPENDED'");
        bodies.add(loginInvalid(EMAIL, PASSWORD));

        assertEquals(1, bodies.size(), bodies.toString());
        assertNull(lastLogin());
    }

    @Test
    void userWithoutPhoneIsNotFoundByPhone() throws Exception {
        update("phone = null");

        loginInvalid(PHONE, PASSWORD);
        loginInvalid("null", PASSWORD);
        loginToken(EMAIL);
    }

    @Test
    void accountProblemsAreShownOnlyAfterTheRightPassword() throws Exception {
        update("email_verified = false");
        expectError(login(EMAIL, PASSWORD), 403, "EMAIL_NOT_VERIFIED");
        expectError(login(PHONE, PASSWORD), 403, "EMAIL_NOT_VERIFIED");
        loginInvalid(EMAIL, "Wrong@123");

        // Suspended goes before not verified
        update("status = 'SUSPENDED'");
        expectError(login(EMAIL, PASSWORD), 403, "ACCOUNT_SUSPENDED");
        loginInvalid(EMAIL, "Wrong@123");
        assertNull(lastLogin());
    }

    @Test
    void badBodyIs400() throws Exception {
        for (String json : List.of("", "{}", body("", PASSWORD), body(" ", PASSWORD), body(EMAIL, ""),
                "{\"login\":\"" + EMAIL + "\"}", "{\"password\":\"" + PASSWORD + "\"}",
                body("a".repeat(151), PASSWORD), body(EMAIL, "x".repeat(101)))) {
            expectError(postLogin(json), 400, "VALIDATION_FAILED");
        }
    }

    private Jwt loginToken(String login) throws Exception {
        String json = login(login, PASSWORD).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return NimbusJwtDecoder
                .withSecretKey(new SecretKeySpec(jwtSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256)
                .build()
                .decode(JsonPath.read(json, "$.accessToken"));
    }

    private String loginInvalid(String login, String password) throws Exception {
        return expectError(login(login, password), 401, "LOGIN_INVALID").andReturn().getResponse().getContentAsString();
    }

    private ResultActions login(String login, String password) throws Exception {
        return postLogin(body(login, password));
    }

    private ResultActions postLogin(String json) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String body(String login, String password) {
        return "{\"login\":\"" + login + "\",\"password\":\"" + password + "\"}";
    }

    private ResultActions expectError(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private void update(String change) {
        jdbc.update("update users set " + change + " where id = ?", userId);
    }

    private Timestamp lastLogin() {
        return jdbc.queryForObject("select last_login_at from users where id = ?", Timestamp.class, userId);
    }

    private void deleteTestUsers() {
        jdbc.update("delete from users where email like '%@login.test'");
    }
}
