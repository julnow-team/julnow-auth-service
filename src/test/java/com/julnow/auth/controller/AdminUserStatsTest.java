package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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

// GET /api/admin/users/stats against the local Postgres, every test is rolled back
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AdminUserStatsTest {

    private static final String STATS = "/api/admin/users/stats";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private OtpSender otpSender;

    // Same fields as docs/api-contract.md "Users (T37)"
    @Test
    void shapeMatchesTheContract() throws Exception {
        JsonNode json = stats();

        assertEquals(Set.of("asOf", "totalUsers", "tenants", "owners", "paidSubscriptions", "lateOwners",
                "suspendedUsers"), fieldNames(json));
        for (String name : new String[] {"totalUsers", "tenants", "owners"}) {
            assertEquals(Set.of("value", "change"), fieldNames(json.get(name)));
        }
        assertEquals(Set.of("value", "change", "onTrial"), fieldNames(json.get("paidSubscriptions")));
        assertEquals(Set.of("value", "graceDays"), fieldNames(json.get("lateOwners")));
        assertEquals(3, json.get("lateOwners").get("graceDays").asInt());
        Instant.parse(json.get("asOf").asString());
    }

    // The database has other users, so only the difference is checked
    @Test
    void newUsersAreCounted() throws Exception {
        JsonNode before = stats();

        TestUsers.insert(jdbc, "T74x Tenant", "TENANT");
        TestUsers.addSubscription(jdbc, TestUsers.insert(jdbc, "T74x Paid", "OWNER"), "PRO", "ACTIVE");
        TestUsers.addSubscription(jdbc, TestUsers.insert(jdbc, "T74x Trial", "OWNER"), "TRIAL", "TRIALING");
        TestUsers.addSubscription(jdbc, TestUsers.insert(jdbc, "T74x Late", "OWNER"), "PRO", "PAST_DUE");
        TestUsers.insertAdmin(jdbc, "stats.admin", "SUPPORT");

        JsonNode after = stats();
        assertEquals(5, difference(before, after, "/totalUsers/value"));
        assertEquals(1, difference(before, after, "/tenants/value"));
        assertEquals(3, difference(before, after, "/owners/value"));
        assertEquals(1, difference(before, after, "/paidSubscriptions/value"));
        assertEquals(1, difference(before, after, "/paidSubscriptions/onTrial"));
        assertEquals(1, difference(before, after, "/lateOwners/value"));
        assertEquals(0, difference(before, after, "/suspendedUsers"));
    }

    @Test
    void everythingIsZeroWithoutUsers() throws Exception {
        jdbc.update("update users set status = 'DELETED'");

        mockMvc.perform(admin(get(STATS)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUsers.value").value(0))
                .andExpect(jsonPath("$.totalUsers.change").isEmpty())
                .andExpect(jsonPath("$.tenants.value").value(0))
                .andExpect(jsonPath("$.tenants.change").isEmpty())
                .andExpect(jsonPath("$.owners.value").value(0))
                .andExpect(jsonPath("$.owners.change").isEmpty())
                .andExpect(jsonPath("$.paidSubscriptions.value").value(0))
                .andExpect(jsonPath("$.paidSubscriptions.change").isEmpty())
                .andExpect(jsonPath("$.paidSubscriptions.onTrial").value(0))
                .andExpect(jsonPath("$.lateOwners.value").value(0))
                .andExpect(jsonPath("$.suspendedUsers").value(0));
    }

    @Test
    void changeIsAgainstTheUsersOf30DaysAgo() throws Exception {
        jdbc.update("update users set status = 'DELETED'");
        long old = TestUsers.insert(jdbc, "T74x Old", "TENANT");
        jdbc.update("update users set created_at = now() - interval '31 days' where id = ?", old);
        long recent = TestUsers.insert(jdbc, "T74x Recent", "TENANT");
        jdbc.update("update users set created_at = now() - interval '29 days' where id = ?", recent);
        TestUsers.insert(jdbc, "T74x Owner", "OWNER");

        JsonNode json = stats();
        assertEquals("200.0", json.at("/totalUsers/change").asString());
        assertEquals("100.0", json.at("/tenants/change").asString());
        assertEquals(1, json.at("/owners/value").asInt());
        assertTrue(json.at("/owners/change").isNull());
    }

    @Test
    void ownersChangeIsAgainstTheOwnersOf30DaysAgo() throws Exception {
        jdbc.update("update users set status = 'DELETED'");
        long old = TestUsers.insert(jdbc, "T74x Old Owner", "OWNER");
        jdbc.update("update users set created_at = now() - interval '31 days' where id = ?", old);
        TestUsers.insert(jdbc, "T74x New Owner", "OWNER");

        JsonNode json = stats();
        assertEquals(2, json.at("/owners/value").asInt());
        assertEquals("100.0", json.at("/owners/change").asString());
    }

    @Test
    void endedSubscriptionsAreOnlyCountedAsOwners() throws Exception {
        JsonNode before = stats();

        TestUsers.addSubscription(jdbc, TestUsers.insert(jdbc, "T74x Expired", "OWNER"), "TRIAL", "EXPIRED");
        TestUsers.addSubscription(jdbc, TestUsers.insert(jdbc, "T74x Cancelled", "OWNER"), "PRO", "CANCELLED");

        JsonNode after = stats();
        assertEquals(2, difference(before, after, "/owners/value"));
        assertEquals(0, difference(before, after, "/paidSubscriptions/value"));
        assertEquals(0, difference(before, after, "/paidSubscriptions/onTrial"));
        assertEquals(0, difference(before, after, "/lateOwners/value"));
    }

    @Test
    void onlyAdminsWithThePermission() throws Exception {
        expectError(get(STATS), 401, "UNAUTHORIZED");
        expectError(user(get(STATS), "TENANT", "USERS_VIEW"), 403, "FORBIDDEN");
        expectError(user(get(STATS), "TENANT", "USERS_MANAGE"), 403, "FORBIDDEN");
        expectError(user(get(STATS), "OWNER", "USERS_VIEW"), 403, "FORBIDDEN");
        expectError(user(get(STATS), "ADMIN", ""), 403, "FORBIDDEN");
        expectError(user(get(STATS), "ADMIN", "USERS_MANAGE,OVERVIEW_VIEW"), 403, "FORBIDDEN");
    }

    private JsonNode stats() throws Exception {
        String body = mockMvc.perform(admin(get(STATS)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return new ObjectMapper().readTree(body);
    }

    private static long difference(JsonNode before, JsonNode after, String path) {
        return after.at(path).asLong() - before.at(path).asLong();
    }

    private static MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder request) {
        return user(request, "ADMIN", "USERS_VIEW");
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
