package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.julnow.auth.TestUsers;
import com.julnow.auth.service.service.OtpSender;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// GET /api/admin/auth/stats against the local Postgres, every test is rolled back.
// The database has other users, so only the difference is checked
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AdminStatsTest {

    private static final String STATS = "/api/admin/auth/stats";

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

    @Autowired
    private SqlSessionTemplate sqlSession;

    @MockitoBean
    private OtpSender otpSender;

    @BeforeEach
    void resetClock() {
        clock.reset();
    }

    // Same fields as docs/api-contract.md "Overview (T50)"
    @Test
    void shapeMatchesTheContract() throws Exception {
        JsonNode json = stats();

        assertEquals(Set.of("range", "asOf", "totalUsers", "paidSubscriptions", "subscriptionHealth",
                "ownerJourney"), fieldNames(json));
        assertEquals(Set.of("value", "change"), fieldNames(json.get("totalUsers")));
        assertEquals(Set.of("value", "change", "onTrial"), fieldNames(json.get("paidSubscriptions")));
        assertTrue(json.at("/paidSubscriptions/change").isNull());
        assertEquals(Set.of("plans", "lateOwners", "trialsEndingNext7Days"),
                fieldNames(json.get("subscriptionHealth")));
        assertEquals(Set.of("signups", "startedTrial"), fieldNames(json.get("ownerJourney")));
        assertEquals("30d", json.get("range").asString());
        assertEquals(clock.instant(), Instant.parse(json.get("asOf").asString()));

        List<String> plans = new ArrayList<>();
        for (JsonNode plan : json.at("/subscriptionHealth/plans")) {
            assertEquals(Set.of("code", "price", "count"), fieldNames(plan));
            plans.add(plan.get("code").asString() + " " + plan.get("price").asInt());
        }
        assertEquals(List.of("PRO 29", "STARTER 15", "TRIAL 0"), plans);
    }

    @Test
    void newUsersAndSubscriptionsAreCounted() throws Exception {
        JsonNode before = stats();

        TestUsers.insert(jdbc, "W15x Tenant", "TENANT");
        subscribe("W15x Pro", "PRO", "ACTIVE");
        subscribe("W15x Starter", "STARTER", "ACTIVE");
        subscribe("W15x Trial", "TRIAL", "TRIALING");
        subscribe("W15x Late", "PRO", "PAST_DUE");
        subscribe("W15x Expired", "TRIAL", "EXPIRED");
        subscribe("W15x Cancelled", "STARTER", "CANCELLED");
        TestUsers.insertAdmin(jdbc, "w15.admin", "SUPPORT");

        JsonNode after = stats();
        assertEquals(8, difference(before, after, "/totalUsers/value"));
        assertEquals(2, difference(before, after, "/paidSubscriptions/value"));
        assertEquals(1, difference(before, after, "/paidSubscriptions/onTrial"));
        assertEquals(1, difference(before, after, "/subscriptionHealth/lateOwners"));
        assertEquals(1, difference(before, after, "/subscriptionHealth/plans/0/count"));
        assertEquals(1, difference(before, after, "/subscriptionHealth/plans/1/count"));
        assertEquals(1, difference(before, after, "/subscriptionHealth/plans/2/count"));
        // The admin is not a signup
        assertEquals(7, difference(before, after, "/ownerJourney/signups"));
        assertEquals(6, difference(before, after, "/ownerJourney/startedTrial"));
    }

    @Test
    void deletedUsersAreNotCounted() throws Exception {
        JsonNode before = stats();

        long pro = subscribe("W15x Gone Pro", "PRO", "ACTIVE");
        long starter = subscribe("W15x Gone Starter", "STARTER", "ACTIVE");
        long trial = subscribe("W15x Gone Trial", "TRIAL", "TRIALING");
        long late = subscribe("W15x Gone Late", "PRO", "PAST_DUE");
        jdbc.update("update users set status = 'DELETED' where id in (?, ?, ?, ?)", pro, starter, trial, late);

        JsonNode after = stats();
        for (String path : new String[] {"/totalUsers/value", "/paidSubscriptions/value",
                "/paidSubscriptions/onTrial", "/subscriptionHealth/lateOwners",
                "/subscriptionHealth/trialsEndingNext7Days", "/subscriptionHealth/plans/0/count",
                "/subscriptionHealth/plans/1/count", "/subscriptionHealth/plans/2/count",
                "/ownerJourney/signups", "/ownerJourney/startedTrial"}) {
            assertEquals(0, difference(before, after, path), path);
        }
    }

    @Test
    void trialsThatEndInTheNext7Days() throws Exception {
        Duration week = Duration.ofDays(7);
        JsonNode before = stats();

        endsIn("W15x Seven Days", "TRIALING", week);
        endsIn("W15x Tomorrow", "TRIALING", Duration.ofDays(1));
        endsIn("W15x Later", "TRIALING", week.plusSeconds(1));
        endsIn("W15x Ends Now", "TRIALING", Duration.ZERO);
        endsIn("W15x Paid", "ACTIVE", Duration.ofDays(1));

        assertEquals(2, difference(before, stats(), "/subscriptionHealth/trialsEndingNext7Days"));
    }

    @Test
    void ownerJourneyIsTheLast30Days() throws Exception {
        JsonNode before = stats();
        Duration range = Duration.ofDays(30);

        startedAgo("W15x First Day", range);
        startedAgo("W15x Too Old", range.plusSeconds(1));

        JsonNode after = stats();
        assertEquals(1, difference(before, after, "/ownerJourney/signups"));
        assertEquals(1, difference(before, after, "/ownerJourney/startedTrial"));
        // Both are still users with a trial today
        assertEquals(2, difference(before, after, "/totalUsers/value"));
        assertEquals(2, difference(before, after, "/paidSubscriptions/onTrial"));
    }

    @Test
    void plansWithoutSubscriptionsAreSentWith0() throws Exception {
        jdbc.update("update users set status = 'DELETED'");

        mockMvc.perform(admin(get(STATS)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUsers.value").value(0))
                .andExpect(jsonPath("$.totalUsers.change").isEmpty())
                .andExpect(jsonPath("$.subscriptionHealth.plans.length()").value(3))
                .andExpect(jsonPath("$.subscriptionHealth.plans[0].count").value(0))
                .andExpect(jsonPath("$.subscriptionHealth.plans[1].count").value(0))
                .andExpect(jsonPath("$.subscriptionHealth.plans[2].count").value(0))
                .andExpect(jsonPath("$.subscriptionHealth.lateOwners").value(0))
                .andExpect(jsonPath("$.subscriptionHealth.trialsEndingNext7Days").value(0))
                .andExpect(jsonPath("$.ownerJourney.signups").value(0))
                .andExpect(jsonPath("$.ownerJourney.startedTrial").value(0));
    }

    @Test
    void sameNumbersAsTheUsersPage() throws Exception {
        subscribe("W15x Pro", "PRO", "ACTIVE");
        subscribe("W15x Trial", "TRIAL", "TRIALING");
        subscribe("W15x Late", "PRO", "PAST_DUE");

        JsonNode overview = stats();
        JsonNode users = read(user(get("/api/admin/users/stats"), "ADMIN", "USERS_VIEW"));

        assertEquals(users.get("totalUsers"), overview.get("totalUsers"));
        assertEquals(users.get("paidSubscriptions"), overview.get("paidSubscriptions"));
        assertEquals(users.at("/lateOwners/value").asLong(), overview.at("/subscriptionHealth/lateOwners").asLong());
    }

    @Test
    void onlyAdminsWithThePermission() throws Exception {
        expectError(get(STATS), 401, "UNAUTHORIZED");
        expectError(user(get(STATS), "TENANT", "OVERVIEW_VIEW"), 403, "FORBIDDEN");
        expectError(user(get(STATS), "OWNER", "OVERVIEW_VIEW"), 403, "FORBIDDEN");
        expectError(user(get(STATS), "ADMIN", ""), 403, "FORBIDDEN");
        expectError(user(get(STATS), "ADMIN", "USERS_VIEW,LISTINGS_VIEW"), 403, "FORBIDDEN");
    }

    // Started 5 days ago and ends in 3 days, so it is inside every range
    private long subscribe(String name, String planCode, String status) {
        long id = TestUsers.insert(jdbc, name, "OWNER");
        TestUsers.addSubscription(jdbc, id, planCode, status);
        jdbc.update("update subscriptions set started_at = ?, current_period_end = ? where user_id = ?",
                Timestamp.from(clock.instant().minus(Duration.ofDays(5))),
                Timestamp.from(clock.instant().plus(Duration.ofDays(3))), id);
        return id;
    }

    private void endsIn(String name, String status, Duration time) {
        long id = subscribe(name, "TRIAL", status);
        jdbc.update("update subscriptions set started_at = ?, current_period_end = ? where user_id = ?",
                Timestamp.from(clock.instant().minus(Duration.ofDays(20))),
                Timestamp.from(clock.instant().plus(time)), id);
    }

    // The user signed up and started the trial that long ago, the trial still runs
    private void startedAgo(String name, Duration time) {
        long id = subscribe(name, "TRIAL", "TRIALING");
        Timestamp then = Timestamp.from(clock.instant().minus(time));
        jdbc.update("update users set created_at = ? where id = ?", then, id);
        jdbc.update("update subscriptions set started_at = ?, current_period_end = ? where user_id = ?",
                then, Timestamp.from(clock.instant().plus(Duration.ofDays(30))), id);
    }

    private JsonNode stats() throws Exception {
        // The clock stands still, so MyBatis would answer from its cache and miss the rows added by the test
        sqlSession.clearCache();
        return read(admin(get(STATS)));
    }

    private JsonNode read(MockHttpServletRequestBuilder request) throws Exception {
        String body = mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return new ObjectMapper().readTree(body);
    }

    private static long difference(JsonNode before, JsonNode after, String path) {
        return after.at(path).asLong() - before.at(path).asLong();
    }

    private static MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder request) {
        return user(request, "ADMIN", "OVERVIEW_VIEW");
    }

    private static MockHttpServletRequestBuilder user(MockHttpServletRequestBuilder request, String role,
                                                      String permissions) {
        return request
                .header("X-User-Id", "3")
                .header("X-User-Role", role)
                .header("X-User-Permissions", permissions);
    }

    private void expectError(MockHttpServletRequestBuilder request, int status, String code) throws Exception {
        mockMvc.perform(request)
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    private static Set<String> fieldNames(JsonNode node) {
        return node.properties().stream().map(Map.Entry::getKey).collect(Collectors.toSet());
    }
}
