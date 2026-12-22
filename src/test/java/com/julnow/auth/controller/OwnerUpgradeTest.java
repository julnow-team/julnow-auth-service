package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.julnow.auth.mapper.subscription.SubscriptionMapper;
import com.julnow.auth.service.service.OtpSender;

// POST /api/auth/upgrade-to-owner against the local Postgres. The gateway headers are sent by hand here
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OwnerUpgradeTest {

    private static final String EMAIL = "dara@upgrade.test";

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
    private MutableClock clock;

    @MockitoBean
    private OtpSender otpSender;

    @MockitoSpyBean
    private SubscriptionMapper subscriptionMapper;

    @Value("${julnow.jwt.secret}")
    private String jwtSecret;

    private Long userId;

    @BeforeEach
    void setUp() {
        clock.reset();
        deleteTestUsers();
        jdbc.update("insert into users (full_name, email, password_hash, role, email_verified) "
                + "values ('Sok Dara', ?, 'not-used', 'TENANT', true)", EMAIL);
        userId = jdbc.queryForObject("select id from users where email = ?", Long.class, EMAIL);
    }

    @AfterEach
    void tearDown() {
        deleteTestUsers();
    }

    @Test
    void tenantBecomesOwnerWithATrial() throws Exception {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        Instant end = now.plus(Duration.ofDays(14));

        String body = upgrade().andExpect(status().isOk())
                .andExpect(jsonPath("$.user.id").value(userId))
                .andExpect(jsonPath("$.user.role").value("OWNER"))
                .andExpect(jsonPath("$.user.emailVerified").value(true))
                .andExpect(jsonPath("$.subscription.planCode").value("TRIAL"))
                .andExpect(jsonPath("$.subscription.status").value("TRIALING"))
                .andExpect(jsonPath("$.subscription.startedAt").value(now.toString()))
                .andExpect(jsonPath("$.subscription.endsAt").value(end.toString()))
                .andReturn().getResponse().getContentAsString();

        assertEquals("OWNER", role());
        Map<String, Object> row = jdbc.queryForMap("select * from subscriptions where user_id = ?", userId);
        assertEquals("TRIAL", row.get("plan_code"));
        assertEquals("TRIALING", row.get("status"));
        assertEquals(now, ((Timestamp) row.get("started_at")).toInstant());
        assertEquals(end, ((Timestamp) row.get("current_period_end")).toInstant());

        Jwt jwt = decode(JsonPath.read(body, "$.accessToken"));
        assertEquals(String.valueOf(userId), jwt.getSubject());
        assertEquals("OWNER", jwt.getClaimAsString("role"));
    }

    // Rolled back, the plans table is shared
    @Test
    @Transactional
    void trialLengthComesFromThePlan() throws Exception {
        jdbc.update("update plans set trial_days = 30 where code = 'TRIAL'");
        Instant end = clock.instant().truncatedTo(ChronoUnit.MICROS).plus(Duration.ofDays(30));

        upgrade().andExpect(status().isOk())
                .andExpect(jsonPath("$.subscription.endsAt").value(end.toString()));
    }

    @Test
    void secondCallDoesNotMakeTheTrialLonger() throws Exception {
        upgrade().andExpect(status().isOk());
        Instant end = trialEnd();
        clock.plus(Duration.ofDays(3));

        // The old token still says TENANT
        expectError(upgrade(userId, "TENANT"), 409, "ALREADY_OWNER");
        expectError(upgrade(userId, "OWNER"), 409, "ALREADY_OWNER");
        assertEquals(end, trialEnd());
    }

    @Test
    void tenantWithAnOldSubscriptionGetsNoNewTrial() throws Exception {
        upgrade().andExpect(status().isOk());
        jdbc.update("update users set role = 'TENANT' where id = ?", userId);

        expectError(upgrade(), 409, "ALREADY_OWNER");
        assertEquals("TENANT", role());
    }

    @Test
    void twoCallsAtTheSameTimeStartOneTrial() throws Exception {
        Callable<Integer> call = () -> upgrade().andReturn().getResponse().getStatus();

        assertEquals(List.of(200, 409), runTogether(call, call));
        assertEquals(1, subscriptions());
    }

    @Test
    void roleStaysTenantWhenTheSubscriptionIsNotSaved() throws Exception {
        doThrow(new IllegalStateException("insert failed")).when(subscriptionMapper).insert(any());

        expectError(upgrade(), 500, "INTERNAL_ERROR");
        assertEquals("TENANT", role());
        assertEquals(0, subscriptions());
    }

    @Test
    void noLoginIs401() throws Exception {
        expectError(mockMvc.perform(post("/api/auth/upgrade-to-owner")), 401, "UNAUTHORIZED");
        expectError(upgrade(userId + 100_000, "TENANT"), 401, "UNAUTHORIZED");

        jdbc.update("update users set status = 'DELETED' where id = ?", userId);
        expectError(upgrade(), 401, "UNAUTHORIZED");
        expectNoChange();
    }

    @Test
    void suspendedUserIs403() throws Exception {
        jdbc.update("update users set status = 'SUSPENDED' where id = ?", userId);

        expectError(upgrade(), 403, "ACCOUNT_SUSPENDED");
        expectNoChange();
    }

    @Test
    void emailMustBeVerified() throws Exception {
        jdbc.update("update users set email_verified = false where id = ?", userId);

        expectError(upgrade(), 403, "EMAIL_NOT_VERIFIED");
        expectNoChange();
    }

    @Test
    void adminCanNotBecomeOwner() throws Exception {
        jdbc.update("update users set role = 'ADMIN', username = 'upgrade.admin', admin_role_code = 'SUPPORT' "
                + "where id = ?", userId);

        // Also when the token says TENANT, the database decides
        expectError(upgrade(userId, "ADMIN"), 403, "FORBIDDEN");
        expectError(upgrade(userId, "TENANT"), 403, "FORBIDDEN");
        jdbc.update("update users set account_expires_at = now() - interval '1 day' where id = ?", userId);
        expectError(upgrade(userId, "ADMIN"), 403, "FORBIDDEN");
        assertEquals("ADMIN", role());
        assertEquals(0, subscriptions());
    }

    private ResultActions upgrade() throws Exception {
        return upgrade(userId, "TENANT");
    }

    private ResultActions upgrade(Long id, String role) throws Exception {
        return mockMvc.perform(post("/api/auth/upgrade-to-owner")
                .header("X-User-Id", String.valueOf(id))
                .header("X-User-Role", role));
    }

    private ResultActions expectError(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private void expectNoChange() {
        assertEquals("TENANT", role());
        assertEquals(0, subscriptions());
    }

    // Starts both requests together and returns the two status codes, sorted
    private List<Integer> runTogether(Callable<Integer> first, Callable<Integer> second) throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> one = pool.submit(() -> {
                start.await();
                return first.call();
            });
            Future<Integer> two = pool.submit(() -> {
                start.await();
                return second.call();
            });
            return Stream.of(one.get(), two.get()).sorted().toList();
        } finally {
            pool.shutdownNow();
        }
    }

    private String role() {
        return jdbc.queryForObject("select role from users where id = ?", String.class, userId);
    }

    private int subscriptions() {
        return jdbc.queryForObject("select count(*) from subscriptions where user_id = ?", Integer.class, userId);
    }

    private Instant trialEnd() {
        return jdbc.queryForObject("select current_period_end from subscriptions where user_id = ?",
                Timestamp.class, userId).toInstant();
    }

    private Jwt decode(String token) {
        return NimbusJwtDecoder
                .withSecretKey(new SecretKeySpec(jwtSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256)
                .build()
                .decode(token);
    }

    // Subscriptions first, the foreign key does not cascade
    private void deleteTestUsers() {
        jdbc.update("delete from subscriptions where user_id in (select id from users where email like '%@upgrade.test')");
        jdbc.update("delete from users where email like '%@upgrade.test'");
    }
}
