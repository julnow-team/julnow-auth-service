package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.julnow.auth.TestUsers;
import com.julnow.auth.service.service.OtpSender;

// The plan of an owner, for the app and for listing-service. Every test is rolled back.
// MockMvc prints the headers, so its print is off to check the log for the secret
@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
@Transactional
@ExtendWith(OutputCaptureExtension.class)
class OwnerPlanTest {

    private static final String SECRET_HEADER = "X-Internal-Secret";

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
    private SqlSessionTemplate sqlSession;

    @Autowired
    private MutableClock clock;

    @Value("${julnow.internal.secret}")
    private String secret;

    @MockitoBean
    private OtpSender otpSender;

    private long ownerId;

    @BeforeEach
    void setUp() {
        clock.reset();
        ownerId = TestUsers.insert(jdbc, "Sok Dara", "OWNER");
        TestUsers.addSubscription(jdbc, ownerId, "TRIAL", "TRIALING");
    }

    @Test
    void limitsOfTheRunningPlans() throws Exception {
        Instant end = clock.instant().plus(10, ChronoUnit.DAYS);
        String[] plans = {"TRIAL", "STARTER", "PRO"};
        int[] limits = {5, 5, 10};
        for (int i = 0; i < plans.length; i++) {
            String status = i == 0 ? "TRIALING" : "ACTIVE";
            setSubscription(plans[i], status, end);
            internalPlan(ownerId).andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(5))
                    .andExpect(jsonPath("$.ownerId").value(ownerId))
                    .andExpect(jsonPath("$.planCode").value(plans[i]))
                    .andExpect(jsonPath("$.status").value(status))
                    .andExpect(jsonPath("$.endsAt").value(end.toString()))
                    .andExpect(jsonPath("$.listingLimit").value(limits[i]));
            myPlan("OWNER").andExpect(status().isOk())
                    .andExpect(jsonPath("$.planCode").value(plans[i]))
                    .andExpect(jsonPath("$.listingLimit").value(limits[i]));
        }
    }

    // The billing job did not run yet, the status is still TRIALING
    @Test
    void trialThatIsOverHasNoLimitLeft() throws Exception {
        setSubscription("TRIAL", "TRIALING", clock.instant().plus(14, ChronoUnit.DAYS));
        clock.plus(Duration.ofDays(14).minusMillis(1));
        internalPlan(ownerId).andExpect(jsonPath("$.listingLimit").value(5));

        clock.plus(Duration.ofMillis(1));
        internalPlan(ownerId).andExpect(jsonPath("$.status").value("TRIALING"))
                .andExpect(jsonPath("$.listingLimit").value(0));
        myPlan("OWNER").andExpect(jsonPath("$.listingLimit").value(0));
    }

    // What listing-service sees of a late plan
    @Test
    void latePlanKeepsTheLimitUntilTheGraceIsOver() throws Exception {
        setSubscription("PRO", "PAST_DUE", clock.instant().minus(1, ChronoUnit.DAYS));
        jdbc.update("update subscriptions set grace_until = ? where user_id = ?",
                Timestamp.from(clock.instant().plus(2, ChronoUnit.DAYS)), ownerId);
        internalPlan(ownerId).andExpect(jsonPath("$.status").value("PAST_DUE"))
                .andExpect(jsonPath("$.listingLimit").value(10));
        clock.plus(Duration.ofDays(2));
        internalPlan(ownerId).andExpect(jsonPath("$.listingLimit").value(0));
    }

    // The renewal waits for the job, at most 3 days
    @Test
    void activePlanKeepsTheLimitForThreeMoreDays() throws Exception {
        setSubscription("PRO", "ACTIVE", clock.instant());
        clock.plus(Duration.ofDays(3).minusMillis(1));
        internalPlan(ownerId).andExpect(jsonPath("$.listingLimit").value(10));
        clock.plus(Duration.ofMillis(1));
        internalPlan(ownerId).andExpect(jsonPath("$.listingLimit").value(0));
    }

    @Test
    void otherStatusesAndUnknownOwnersHaveNoLimit() throws Exception {
        for (String status : new String[] {"CANCELLED", "EXPIRED"}) {
            setSubscription("PRO", status, clock.instant().plus(5, ChronoUnit.DAYS));
            internalPlan(ownerId).andExpect(jsonPath("$.status").value(status))
                    .andExpect(jsonPath("$.listingLimit").value(0));
        }
        internalPlan(999999999L).andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerId").value(999999999))
                .andExpect(jsonPath("$.planCode").isEmpty())
                .andExpect(jsonPath("$.listingLimit").value(0));
    }

    @Test
    void internalPathNeedsTheSecret(CapturedOutput output) throws Exception {
        String path = "/internal/owners/" + ownerId + "/plan";
        expectForbidden(mockMvc.perform(get(path)));
        expectForbidden(mockMvc.perform(get(path).header(SECRET_HEADER, "")));
        expectForbidden(mockMvc.perform(get(path).header(SECRET_HEADER, secret + "x")));
        // A normal owner or admin login does not help
        for (String role : new String[] {"OWNER", "ADMIN"}) {
            expectForbidden(mockMvc.perform(get(path).header("X-User-Id", String.valueOf(ownerId))
                    .header("X-User-Role", role)));
        }
        expectForbidden(mockMvc.perform(post("/internal/anything")));
        // The secret opens only /internal
        mockMvc.perform(get("/api/subscriptions/me").header(SECRET_HEADER, secret))
                .andExpect(status().isUnauthorized());
        internalPlan(ownerId).andExpect(status().isOk());
        assertFalse(output.getAll().contains(secret));
    }

    @Test
    void plansAreForEveryLoggedInUser() throws Exception {
        mockMvc.perform(get("/api/subscriptions/plans")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/subscriptions/plans").header("X-User-Id", "1").header("X-User-Role", "TENANT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].code").value("TRIAL"))
                .andExpect(jsonPath("$.items[0].trialDays").value(14))
                .andExpect(jsonPath("$.items[1].code").value("STARTER"))
                .andExpect(jsonPath("$.items[1].priceMonthly").value(15.00))
                .andExpect(jsonPath("$.items[2].code").value("PRO"))
                .andExpect(jsonPath("$.items[2].listingLimit").value(10));
    }

    @Test
    void myPlanIsOnlyForOwners() throws Exception {
        jdbc.update("update users set role = 'TENANT' where id = ?", ownerId);
        expectForbidden(myPlan("OWNER"));
    }

    private ResultActions internalPlan(long id) throws Exception {
        return mockMvc.perform(get("/internal/owners/" + id + "/plan").header(SECRET_HEADER, secret));
    }

    private ResultActions myPlan(String role) throws Exception {
        return mockMvc.perform(get("/api/subscriptions/me").header("X-User-Id", String.valueOf(ownerId))
                .header("X-User-Role", role));
    }

    private void expectForbidden(ResultActions result) throws Exception {
        result.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    private void setSubscription(String plan, String status, Instant end) {
        jdbc.update("update subscriptions set plan_code = ?, status = ?, started_at = ?, current_period_end = ? "
                + "where user_id = ?", plan, status, Timestamp.from(end.minus(30, ChronoUnit.DAYS)),
                Timestamp.from(end), ownerId);
        // One transaction per test, MyBatis would give the old row again
        sqlSession.clearCache();
    }
}
