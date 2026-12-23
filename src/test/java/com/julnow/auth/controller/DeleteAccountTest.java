package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;

import com.julnow.auth.TestUsers;
import com.julnow.auth.mapper.audit.AuditLogMapper;
import com.julnow.auth.mapper.auth.RefreshTokenMapper;
import com.julnow.auth.service.service.OtpSender;

// DELETE /api/auth/me against the local Postgres. The gateway headers are sent by hand here.
// Nothing is rolled back by the test, so a missing rollback in the service is seen
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DeleteAccountTest {

    private static final String EMAIL = "sok.dara@users.test";
    private static final String PHONE = "+85510000051";
    private static final String PASSWORD = "Secret@123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private OtpSender otpSender;

    @MockitoSpyBean
    private AuditLogMapper auditLogMapper;

    @MockitoSpyBean
    private RefreshTokenMapper refreshTokenMapper;

    private long userId;
    private long otherId;

    @BeforeEach
    void setUp() {
        TestUsers.deleteAll(jdbc);
        userId = TestUsers.insert(jdbc, "Sok Dara", "TENANT");
        jdbc.update("update users set phone = ?, password_hash = ?, phone_verified = true, location = 'Phnom Penh', "
                + "bio = 'Hello', avatar_url = 'https://img.test/dara.jpg' where id = ?",
                PHONE, passwordEncoder.encode(PASSWORD), userId);
        addCode(userId, EMAIL);
        TestUsers.addRefreshToken(jdbc, userId, "w11-one");
        TestUsers.addRefreshToken(jdbc, userId, "w11-two");

        otherId = TestUsers.insert(jdbc, "Keo Bopha", "TENANT");
        addCode(otherId, "keo.bopha@users.test");
        TestUsers.addRefreshToken(jdbc, otherId, "w11-other");
    }

    // A deleted user has another email, so deleteAll does not find it
    @AfterEach
    void tearDown() {
        TestUsers.deleteAll(jdbc);
        jdbc.update("delete from audit_logs where admin_id = ?", userId);
        jdbc.update("delete from users where id = ?", userId);
    }

    @Test
    void rowIsWipedAndKeepsItsId() throws Exception {
        deleteAccount(PASSWORD).andExpect(status().isNoContent()).andExpect(content().string(""));

        Map<String, Object> row = row();
        assertEquals("DELETED", row.get("status"));
        assertEquals("Deleted user", row.get("full_name"));
        String email = (String) row.get("email");
        assertTrue(email.matches("deleted-" + userId + "-[0-9a-f-]{36}@deleted\\.invalid"), email);
        assertNull(row.get("phone"));
        assertNull(row.get("avatar_url"));
        assertNull(row.get("location"));
        assertNull(row.get("bio"));
        assertEquals(false, row.get("email_verified"));
        assertEquals(false, row.get("phone_verified"));
        assertFalse(passwordEncoder.matches(PASSWORD, (String) row.get("password_hash")));
    }

    @Test
    void allRefreshTokensAreRevokedAndCodesDeleted() throws Exception {
        deleteAccount(PASSWORD).andExpect(status().isNoContent());

        assertEquals(0, openTokens(userId));
        assertEquals(2, jdbc.queryForObject("select count(*) from refresh_tokens where user_id = ?",
                Integer.class, userId));
        assertEquals(0, codes(userId));
        // Nothing of another user
        assertEquals(1, openTokens(otherId));
        assertEquals(1, codes(otherId));
    }

    @Test
    void oneAuditRowWithoutPersonalData() throws Exception {
        deleteAccount(PASSWORD).andExpect(status().isNoContent());

        Map<String, Object> audit = jdbc.queryForMap("select * from audit_logs where admin_id = ?", userId);
        assertEquals("DELETE_ACCOUNT", audit.get("action"));
        assertEquals("USER", audit.get("target_type"));
        assertEquals(userId, audit.get("target_id"));
        assertNull(audit.get("detail"));
        assertNotNull(audit.get("created_at"));
    }

    @Test
    void nothingIsSavedWhenTheAuditRowFails() throws Exception {
        Map<String, Object> before = row();
        doThrow(new IllegalStateException("insert failed")).when(auditLogMapper).insert(any(), any(), any(), any(), any());

        expectError(deleteAccount(PASSWORD), 500, "INTERNAL_ERROR");
        expectNoChange(before);
    }

    @Test
    void nothingIsSavedWhenTheTokensAreNotRevoked() throws Exception {
        Map<String, Object> before = row();
        doThrow(new IllegalStateException("update failed")).when(refreshTokenMapper).revokeAll(any(), any());

        expectError(deleteAccount(PASSWORD), 500, "INTERNAL_ERROR");
        expectNoChange(before);
    }

    @Test
    void wrongPasswordChangesNothing() throws Exception {
        Map<String, Object> before = row();
        // The last one is over the 72 bytes of BCrypt
        for (String password : List.of("Wrong@123", "secret@123", PASSWORD + " ", "ខ".repeat(30))) {
            expectError(deleteAccount(password), 400, "PASSWORD_INVALID");
        }
        for (String body : List.of("", "null", "{}", "{\"password\": null}", "{\"password\": \"  \"}",
                "{\"password\": \"" + "a".repeat(101) + "\"}")) {
            expectError(send(body, "TENANT"), 400, "VALIDATION_FAILED");
        }
        expectNoChange(before);
    }

    @Test
    void ownerCanNotDelete() throws Exception {
        jdbc.update("update users set role = 'OWNER' where id = ?", userId);
        Map<String, Object> before = row();

        expectError(deleteAccount(PASSWORD, "OWNER"), 409, "OWNER_DELETE_NOT_ALLOWED");
        // A token from before the upgrade
        expectError(deleteAccount(PASSWORD, "TENANT"), 409, "OWNER_DELETE_NOT_ALLOWED");
        expectError(deleteAccount("Wrong@123", "OWNER"), 400, "PASSWORD_INVALID");
        expectNoChange(before);
    }

    @Test
    void suspendedUserCanNotDelete() throws Exception {
        jdbc.update("update users set status = 'SUSPENDED' where id = ?", userId);
        Map<String, Object> before = row();

        expectError(deleteAccount(PASSWORD), 403, "ACCOUNT_SUSPENDED");
        expectNoChange(before);
    }

    @Test
    void adminCanNotDelete() throws Exception {
        jdbc.update("update users set role = 'ADMIN', username = 'delete.admin', admin_role_code = 'SUPPORT' "
                + "where id = ?", userId);
        Map<String, Object> before = row();

        expectError(deleteAccount(PASSWORD, "ADMIN"), 403, "FORBIDDEN");
        expectError(deleteAccount(PASSWORD, "TENANT"), 403, "FORBIDDEN");
        expectNoChange(before);
    }

    @Test
    void noLoginIs401() throws Exception {
        Map<String, Object> before = row();
        expectError(mockMvc.perform(delete("/api/auth/me").contentType(MediaType.APPLICATION_JSON)
                .content(password(PASSWORD))), 401, "UNAUTHORIZED");
        expectNoChange(before);
    }

    @Test
    void oldTokenIs401AfterTheDelete() throws Exception {
        deleteAccount(PASSWORD).andExpect(status().isNoContent());
        Map<String, Object> deleted = row();

        expectError(deleteAccount(PASSWORD), 401, "UNAUTHORIZED");
        expectError(mockMvc.perform(get("/api/auth/me")
                .header("X-User-Id", String.valueOf(userId))
                .header("X-User-Role", "TENANT")), 401, "UNAUTHORIZED");
        assertEquals(deleted, row());
        assertEquals(1, audits());
    }

    @Test
    void loginStopsAndTheSameEmailAndPhoneCanRegisterAgain() throws Exception {
        login(EMAIL).andExpect(status().isOk());
        deleteAccount(PASSWORD).andExpect(status().isNoContent());
        Map<String, Object> deleted = row();

        expectError(login(EMAIL), 401, "LOGIN_INVALID");
        expectError(login(PHONE), 401, "LOGIN_INVALID");
        expectError(login((String) deleted.get("email")), 401, "LOGIN_INVALID");

        postJson("/api/auth/register", "{\"fullName\":\"Sok Dara\",\"email\":\"" + EMAIL + "\",\"phone\":\"" + PHONE
                + "\",\"password\":\"" + PASSWORD + "\"}").andExpect(status().isCreated());
        assertEquals(1, jdbc.queryForObject("select count(*) from users where email = ? and phone = ? and id > ?",
                Integer.class, EMAIL, PHONE, userId));
        assertEquals(deleted, row());
    }

    // The upgrade holds the user row, so the delete waits and then sees an owner
    @Test
    void deleteWaitsForTheUpgradeToOwner() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        TransactionStatus transaction = transactionManager.getTransaction(new DefaultTransactionDefinition());
        try {
            mockMvc.perform(post("/api/auth/upgrade-to-owner")
                    .header("X-User-Id", String.valueOf(userId))
                    .header("X-User-Role", "TENANT")).andExpect(status().isOk());
            Future<ResultActions> waiting = pool.submit(() -> deleteAccount(PASSWORD));
            assertThrows(TimeoutException.class, () -> waiting.get(1, TimeUnit.SECONDS));
            transactionManager.commit(transaction);
            expectError(waiting.get(10, TimeUnit.SECONDS), 409, "OWNER_DELETE_NOT_ALLOWED");
        } finally {
            if (!transaction.isCompleted()) {
                transactionManager.rollback(transaction);
            }
            pool.shutdownNow();
        }
        assertEquals("ACTIVE", row().get("status"));
        assertEquals(0, audits());
    }

    private ResultActions deleteAccount(String password) throws Exception {
        return deleteAccount(password, "TENANT");
    }

    private ResultActions deleteAccount(String password, String role) throws Exception {
        return send(password(password), role);
    }

    private ResultActions send(String body, String role) throws Exception {
        return mockMvc.perform(delete("/api/auth/me")
                .header("X-User-Id", String.valueOf(userId))
                .header("X-User-Role", role)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions login(String login) throws Exception {
        return postJson("/api/auth/login", "{\"login\":\"" + login + "\",\"password\":\"" + PASSWORD + "\"}");
    }

    private ResultActions postJson(String path, String json) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String password(String password) {
        return "{\"password\": \"" + password + "\"}";
    }

    private void expectError(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private void expectNoChange(Map<String, Object> before) {
        assertEquals(before, row());
        assertEquals(2, openTokens(userId));
        assertEquals(1, codes(userId));
        assertEquals(0, audits());
    }

    private void addCode(long id, String email) {
        jdbc.update("insert into otp_codes (user_id, purpose, channel, destination, code_hash, expires_at) "
                + "values (?, 'VERIFY_ACCOUNT', 'EMAIL', ?, 'hash', now())", id, email);
    }

    private Map<String, Object> row() {
        return jdbc.queryForMap("select * from users where id = ?", userId);
    }

    private int openTokens(long id) {
        return jdbc.queryForObject("select count(*) from refresh_tokens where user_id = ? and revoked_at is null",
                Integer.class, id);
    }

    private int codes(long id) {
        return jdbc.queryForObject("select count(*) from otp_codes where user_id = ?", Integer.class, id);
    }

    private int audits() {
        return jdbc.queryForObject("select count(*) from audit_logs where admin_id = ? or target_id = ?",
                Integer.class, userId, userId);
    }
}
