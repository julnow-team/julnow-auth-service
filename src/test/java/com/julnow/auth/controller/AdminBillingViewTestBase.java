package com.julnow.auth.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.apache.ibatis.session.SqlSession;
import org.junit.jupiter.api.BeforeEach;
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

// The admin billing pages against the local Postgres, every test is rolled back.
// The database is shared, so tests search for their own owners (S3a) or compare numbers before and after
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
abstract class AdminBillingViewTestBase {

    static final String SUBSCRIPTIONS = "/api/admin/auth/subscriptions";
    static final String INVOICES = "/api/admin/auth/invoices";
    static final String PLANS = "/api/admin/auth/plans";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    private SqlSession sqlSession;

    @MockitoBean
    private OtpSender otpSender;

    long adminId;

    final Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

    @BeforeEach
    void addAdmin() {
        adminId = TestUsers.insertAdmin(jdbc, "s3a.finance", "FINANCE");
    }

    long owner(String name) {
        return TestUsers.insert(jdbc, name, "OWNER");
    }

    // Started 40 days ago
    long subscription(long userId, String planCode, String status, Instant periodEnd, Instant graceUntil) {
        return jdbc.queryForObject("insert into subscriptions (user_id, plan_code, status, started_at, "
                        + "current_period_end, grace_until) values (?, ?, ?, ?, ?, ?) returning id", Long.class,
                userId, planCode, status, time(now.minus(40, ChronoUnit.DAYS)), time(periodEnd), time(graceUntil));
    }

    long invoice(long subscriptionId, String status, String amount, int attempts, Instant createdAt) {
        return jdbc.queryForObject("insert into invoices (subscription_id, plan_code, amount, status, attempt_count, "
                        + "period_start, period_end, created_at, paid_at) values (?, 'PRO', ?::numeric, ?, ?, "
                        + "'2026-12-01', '2026-12-31', ?, ?) returning id", Long.class, subscriptionId, amount, status,
                attempts, time(createdAt), time("PAID".equals(status) ? createdAt : null));
    }

    long payment(long invoiceId, String failureCode, String last4, Instant createdAt) {
        return jdbc.queryForObject("insert into payments (invoice_id, amount, status, failure_code, brand, last4, "
                        + "reference, created_at) values (?, 29, ?, ?, 'VISA', ?, ?, ?) returning id", Long.class,
                invoiceId, failureCode == null ? "SUCCEEDED" : "FAILED", failureCode, last4,
                "TEST-" + UUID.randomUUID().toString().substring(0, 18), time(createdAt));
    }

    void card(long userId, String last4, boolean isDefault) {
        jdbc.update("insert into payment_methods (user_id, brand, last4, is_default) values (?, 'VISA', ?, ?)",
                userId, last4, isDefault);
    }

    static Timestamp time(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    MockHttpServletRequestBuilder admin(String url) {
        return as(get(url), adminId, "ADMIN", "PAYMENTS_VIEW");
    }

    static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, long userId, String role,
                                            String permissions) {
        return request
                .header("X-User-Id", String.valueOf(userId))
                .header("X-User-Role", role)
                .header("X-User-Permissions", permissions);
    }

    String body(String url) throws Exception {
        // The test is one transaction, a real request never sees what MyBatis cached before
        sqlSession.clearCache();
        return mockMvc.perform(admin(url))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    JsonNode json(String url) throws Exception {
        return new ObjectMapper().readTree(body(url));
    }

    void expectError(MockHttpServletRequestBuilder request, int status, String code) throws Exception {
        mockMvc.perform(request)
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    static Set<String> fieldNames(JsonNode node) {
        return node.properties().stream().map(Map.Entry::getKey).collect(Collectors.toSet());
    }
}
