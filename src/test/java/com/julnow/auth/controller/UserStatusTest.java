package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.julnow.auth.TestUsers;
import com.julnow.auth.mapper.audit.AuditLogMapper;
import com.julnow.auth.service.service.OtpSender;

// PATCH /api/admin/users/{id}/status against the local Postgres. The gateway headers are sent by hand here.
// Nothing is rolled back by the test, so a missing rollback in the service is seen
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserStatusTest {

    private static final String SUSPEND = "{\"status\": \"SUSPENDED\", \"reason\": \" Fake listings \"}";
    private static final String REACTIVATE = "{\"status\": \"ACTIVE\"}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private OtpSender otpSender;

    @MockitoSpyBean
    private AuditLogMapper auditLogMapper;

    private long adminId;
    private long userId;

    @BeforeEach
    void setUp() {
        TestUsers.deleteAll(jdbc);
        adminId = TestUsers.insertAdmin(jdbc, "status.admin", "SUPPORT");
        userId = TestUsers.insert(jdbc, "Sok Dara", "OWNER");
        TestUsers.addSubscription(jdbc, userId, "TRIAL", "TRIALING");
        TestUsers.addRefreshToken(jdbc, userId, "t74x-one");
        TestUsers.addRefreshToken(jdbc, userId, "t74x-two");
    }

    @AfterEach
    void tearDown() {
        TestUsers.deleteAll(jdbc);
    }

    @Test
    void suspendSavesEverything() throws Exception {
        String body = change(userId, SUSPEND)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.fullName").value("Sok Dara"))
                .andExpect(jsonPath("$.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.trust").value("VERIFIED"))
                .andExpect(jsonPath("$.plan.code").value("TRIAL"))
                .andExpect(jsonPath("$.length()").value(12))
                .andReturn().getResponse().getContentAsString();

        assertFalse(body.contains("Fake listings"));
        assertEquals("SUSPENDED", userStatus());
        assertEquals(0, openTokens());
        Map<String, Object> row = jdbc.queryForMap("select * from audit_logs where target_id = ?", userId);
        assertEquals(adminId, row.get("admin_id"));
        assertEquals("SUSPEND_USER", row.get("action"));
        assertEquals("USER", row.get("target_type"));
        assertEquals("Fake listings", row.get("detail"));
        assertNotNull(row.get("created_at"));
    }

    @Test
    void reactivateWithAndWithoutAReason() throws Exception {
        change(userId, SUSPEND).andExpect(status().isOk());
        change(userId, REACTIVATE).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
        assertEquals("ACTIVE", userStatus());
        // The user must log in again
        assertEquals(0, openTokens());

        change(userId, SUSPEND).andExpect(status().isOk());
        change(userId, "{\"status\": \"ACTIVE\", \"reason\": \"It was a mistake\"}").andExpect(status().isOk());

        assertEquals(List.of("SUSPEND_USER", "REACTIVATE_USER", "SUSPEND_USER", "REACTIVATE_USER"), audit("action"));
        assertEquals(Arrays.asList("Fake listings", null, "Fake listings", "It was a mistake"), audit("detail"));
    }

    @Test
    void sameStatusTwiceIsSavedOnce() throws Exception {
        change(userId, REACTIVATE).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
        expectNoChange();

        change(userId, SUSPEND).andExpect(status().isOk());
        change(userId, "{\"status\": \"SUSPENDED\", \"reason\": \"Second reason\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        assertEquals(List.of("Fake listings"), audit("detail"));
    }

    // The body can't choose the admin
    @Test
    void adminIdIsTheCaller() throws Exception {
        change(userId, "{\"status\": \"SUSPENDED\", \"reason\": \"Scam\", \"adminId\": 1, \"id\": 1}")
                .andExpect(status().isOk());

        assertEquals(List.of(adminId), audit("admin_id"));
    }

    @Test
    void wrongBodyChangesNothing() throws Exception {
        for (String body : List.of("{}", "{\"status\": \"DELETED\", \"reason\": \"Scam\"}",
                "{\"status\": \"suspended\", \"reason\": \"Scam\"}", "{\"status\": \"\"}", "{\"status\": null}")) {
            expectError(change(userId, body), 400, "STATUS_INVALID");
        }
        for (String body : List.of("{\"status\": \"SUSPENDED\"}", "{\"status\": \"SUSPENDED\", \"reason\": null}",
                suspend("   "), suspend("\\u0000 \\n"))) {
            expectError(change(userId, body), 400, "REASON_REQUIRED");
        }
        expectError(change(userId, suspend("a".repeat(501))), 400, "VALIDATION_FAILED");
        expectError(change(userId, "{\"status\": \"ACTIVE\", \"reason\": \"" + "a".repeat(501) + "\"}"),
                400, "VALIDATION_FAILED");
        for (String body : List.of("", "null", "{", "[]")) {
            expectError(change(userId, body), 400, "VALIDATION_FAILED");
        }
        expectNoChange();
    }

    @Test
    void reasonCanHave500Characters() throws Exception {
        change(userId, suspend("ខ".repeat(500))).andExpect(status().isOk());

        assertEquals(List.of("ខ".repeat(500)), audit("detail"));
    }

    @Test
    void missingUser() throws Exception {
        expectError(change(0, SUSPEND), 404, "USER_NOT_FOUND");
        expectError(change(Long.MAX_VALUE, SUSPEND), 404, "USER_NOT_FOUND");
        expectError(mockMvc.perform(admin(request("99999999999999999999", SUSPEND))), 400, "VALIDATION_FAILED");

        jdbc.update("update users set status = 'DELETED' where id = ?", userId);
        expectError(change(userId, SUSPEND), 404, "USER_NOT_FOUND");
        expectError(change(userId, REACTIVATE), 404, "USER_NOT_FOUND");
        assertEquals("DELETED", userStatus());
        assertEquals(List.of(), audit("action"));
    }

    @Test
    void adminsCanNotBeChanged() throws Exception {
        long other = TestUsers.insertAdmin(jdbc, "other.admin", "MODERATOR");
        long superAdmin = TestUsers.insertAdmin(jdbc, "super.admin", "SUPER_ADMIN");

        for (long id : new long[] {adminId, other, superAdmin}) {
            expectError(change(id, SUSPEND), 403, "FORBIDDEN");
            expectError(change(id, REACTIVATE), 403, "FORBIDDEN");
            assertEquals("ACTIVE", jdbc.queryForObject("select status from users where id = ?", String.class, id));
        }
        assertEquals(0, jdbc.queryForObject("select count(*) from audit_logs where admin_id = ?",
                Integer.class, adminId));
    }

    @Test
    void callerMustStillBeAnActiveAdmin() throws Exception {
        for (String change : List.of("status = 'SUSPENDED'", "status = 'DELETED'",
                "status = 'ACTIVE', account_expires_at = now() - interval '1 day'",
                "account_expires_at = null, role = 'TENANT', username = null, admin_role_code = null")) {
            jdbc.update("update users set " + change + " where id = ?", adminId);

            expectError(change(userId, SUSPEND), 401, "UNAUTHORIZED");
            // Checked before the body
            expectError(change(userId, "{}"), 401, "UNAUTHORIZED");
        }
        expectNoChange();
    }

    @Test
    void onlyAdminsWithThePermission() throws Exception {
        String id = String.valueOf(userId);
        expectError(mockMvc.perform(request(id, SUSPEND)), 401, "UNAUTHORIZED");
        // A permission in the header does not help without the ADMIN role
        expectError(mockMvc.perform(user(request(id, SUSPEND), "TENANT", "USERS_MANAGE")), 403, "FORBIDDEN");
        expectError(mockMvc.perform(user(request(id, SUSPEND), "OWNER", "USERS_MANAGE")), 403, "FORBIDDEN");
        expectError(mockMvc.perform(user(request(id, SUSPEND), "ADMIN", "")), 403, "FORBIDDEN");
        expectError(mockMvc.perform(user(request(id, SUSPEND), "ADMIN", "USERS_VIEW")), 403, "FORBIDDEN");
        expectNoChange();
    }

    @Test
    void nothingIsSavedWhenTheAuditRowFails() throws Exception {
        doThrow(new IllegalStateException("insert failed")).when(auditLogMapper).insert(any(), any(), any(), any(), any());

        expectError(change(userId, SUSPEND), 500, "INTERNAL_ERROR");
        expectNoChange();
    }

    private ResultActions change(long id, String body) throws Exception {
        return mockMvc.perform(admin(request(String.valueOf(id), body)));
    }

    private static MockHttpServletRequestBuilder request(String id, String body) {
        return patch("/api/admin/users/" + id + "/status").contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder request) {
        return user(request, "ADMIN", "USERS_VIEW,USERS_MANAGE");
    }

    private MockHttpServletRequestBuilder user(MockHttpServletRequestBuilder request, String role,
                                               String permissions) {
        return request
                .header("X-User-Id", String.valueOf(adminId))
                .header("X-User-Role", role)
                .header("X-User-Permissions", permissions);
    }

    private static String suspend(String reason) {
        return "{\"status\": \"SUSPENDED\", \"reason\": \"" + reason + "\"}";
    }

    private void expectError(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private void expectNoChange() {
        assertEquals("ACTIVE", userStatus());
        assertEquals(2, openTokens());
        assertEquals(List.of(), audit("action"));
    }

    private String userStatus() {
        return jdbc.queryForObject("select status from users where id = ?", String.class, userId);
    }

    private int openTokens() {
        return jdbc.queryForObject("select count(*) from refresh_tokens where user_id = ? and revoked_at is null",
                Integer.class, userId);
    }

    // One column of the audit rows of the user, oldest first
    private List<Object> audit(String column) {
        return jdbc.queryForList("select " + column + " from audit_logs where target_id = ? order by id", userId)
                .stream().map(row -> row.get(column)).toList();
    }
}
