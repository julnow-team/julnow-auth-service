package com.julnow.auth.controller;

import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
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

// GET /api/admin/users against the local Postgres, every test is rolled back. The gateway headers are sent by hand here
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AdminUserListTest {

    private static final String LIST = "/api/admin/users";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private OtpSender otpSender;

    private long owner;

    @BeforeEach
    void addUsers() {
        TestUsers.insert(jdbc, "T74x Tenant", "TENANT");
        owner = TestUsers.insert(jdbc, "T74x Owner", "OWNER");
        long subscription = TestUsers.addSubscription(jdbc, owner, "PRO", "ACTIVE");
        TestUsers.addInvoice(jdbc, subscription, "PAID", "2026-12-01T08:00:00Z");
    }

    // Same fields as docs/api-contract.md "Users (T37)"
    @Test
    void shapeMatchesTheContract() throws Exception {
        String body = mockMvc.perform(admin(get(LIST + "?q=t74x")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        JsonNode json = new ObjectMapper().readTree(body);
        assertEquals(Set.of("items", "page", "size", "totalItems", "totalPages"), fieldNames(json));
        // No passwordHash, username, location or bio
        JsonNode item = json.get("items").get(0);
        assertEquals(Set.of("id", "fullName", "email", "phone", "avatarUrl", "role", "status", "trust", "plan",
                "billing", "lastLoginAt", "createdAt"), fieldNames(item));
        assertEquals(owner, item.get("id").asLong());
        assertEquals("VERIFIED", item.get("trust").asString());
        assertEquals("PAID", item.get("billing").asString());
        assertEquals("""
                {"code":"PRO","name":"Pro","status":"ACTIVE","endsAt":"2026-12-31T00:00:00Z","graceUntil":null,"cancelAtPeriodEnd":false}""",
                item.get("plan").toString());

        JsonNode tenant = json.get("items").get(1);
        assertTrue(tenant.get("plan").isNull());
        assertTrue(tenant.get("billing").isNull());
        assertTrue(tenant.get("phone").isNull());
    }

    @Test
    void cancelledPlanIsMarked() throws Exception {
        jdbc.update("update subscriptions set cancel_at_period_end = true where user_id = ?", owner);
        mockMvc.perform(admin(get(LIST + "?q=t74x&role=OWNER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].plan.cancelAtPeriodEnd").value(true));
    }

    @Test
    void allFiltersTogether() throws Exception {
        mockMvc.perform(admin(get(LIST
                        + "?q=t74x&role=OWNER&status=ACTIVE&trust=VERIFIED&plan=PRO&billing=PAID&page=0&size=1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].fullName").value(contains("T74x Owner")))
                .andExpect(jsonPath("$.totalItems").value(1));
        mockMvc.perform(admin(get(LIST + "?q=t74x&plan=NONE")))
                .andExpect(jsonPath("$.items[*].fullName").value(contains("T74x Tenant")));
    }

    @Test
    void emptyFiltersAreSkipped() throws Exception {
        mockMvc.perform(admin(get(LIST + "?q=&role=&status=&trust=&plan=&billing=&page=&size=")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].fullName").value("T74x Owner"));
    }

    @Test
    void pageAfterTheLastOneIsEmpty() throws Exception {
        mockMvc.perform(admin(get(LIST + "?q=t74x&size=1&page=1")))
                .andExpect(jsonPath("$.items[*].fullName").value(contains("T74x Tenant")))
                .andExpect(jsonPath("$.totalPages").value(2));
        for (int page : new int[] {2, Integer.MAX_VALUE}) {
            mockMvc.perform(admin(get(LIST + "?q=t74x&size=50&page=" + page)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items").isEmpty())
                    .andExpect(jsonPath("$.totalItems").value(2));
        }
    }

    @Test
    void longestSearchTextWorks() throws Exception {
        mockMvc.perform(admin(get(LIST).param("q", "a".repeat(100)))).andExpect(status().isOk());
        mockMvc.perform(admin(get(LIST).param("q", "T74x\0 Owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void wrongParametersAre400() throws Exception {
        for (String query : List.of("role=BAD", "role=owner", "status=DELETED", "status=BAD", "trust=BAD", "plan=GOLD",
                "billing=REFUNDED", "page=-1", "page=abc", "size=0", "size=51", "size=abc", "q=" + "a".repeat(101))) {
            String body = expectError(admin(get(LIST + "?" + query)), 400, "VALIDATION_FAILED");
            // The wrong value is not sent back
            assertFalse(body.contains("GOLD") || body.contains("aaa"));
        }
    }

    @Test
    void onlyAdminsWithThePermission() throws Exception {
        expectError(get(LIST), 401, "UNAUTHORIZED");
        // A permission in the header does not help without the ADMIN role
        expectError(user(get(LIST), "TENANT", "USERS_VIEW"), 403, "FORBIDDEN");
        expectError(user(get(LIST), "OWNER", "USERS_VIEW"), 403, "FORBIDDEN");
        expectError(user(get(LIST), "ADMIN", ""), 403, "FORBIDDEN");
        expectError(user(get(LIST), "ADMIN", "USERS_MANAGE,LISTINGS_VIEW"), 403, "FORBIDDEN");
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

    private String expectError(MockHttpServletRequestBuilder request, int status, String code) throws Exception {
        return mockMvc.perform(request)
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code))
                .andReturn().getResponse().getContentAsString();
    }

    private static Set<String> fieldNames(JsonNode node) {
        return node.properties().stream().map(Map.Entry::getKey).collect(Collectors.toSet());
    }
}
