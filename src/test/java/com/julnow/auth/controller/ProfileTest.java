package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;

import com.julnow.auth.TestUsers;
import com.julnow.auth.service.service.OtpSender;

// GET and PUT /api/auth/me against the local Postgres. The gateway headers are sent by hand here
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProfileTest {

    private static final String EMAIL = "sok.dara@users.test";
    private static final String PASSWORD = "Secret@123";
    private static final String PHONE = "+85510000041";
    private static final String PHONE_2 = "+85510000042";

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

    private long userId;

    @BeforeEach
    void setUp() {
        TestUsers.deleteAll(jdbc);
        userId = TestUsers.insert(jdbc, "Sok Dara", "TENANT");
        change("phone = '" + PHONE + "', phone_verified = true, location = 'Phnom Penh', bio = 'Hello', "
                + "avatar_url = 'https://img.test/dara.jpg'");
    }

    @AfterEach
    void tearDown() {
        TestUsers.deleteAll(jdbc);
    }

    @Test
    void profileHasTheSavedData() throws Exception {
        profile().andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.fullName").value("Sok Dara"))
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.phone").value(PHONE))
                .andExpect(jsonPath("$.role").value("TENANT"))
                .andExpect(jsonPath("$.emailVerified").value(true))
                .andExpect(jsonPath("$.avatarUrl").value("https://img.test/dara.jpg"))
                .andExpect(jsonPath("$.location").value("Phnom Penh"))
                .andExpect(jsonPath("$.bio").value("Hello"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.length()").value(10));
    }

    // The token can still say TENANT
    @Test
    void ownerHasAProfileToo() throws Exception {
        change("role = 'OWNER'");

        profile().andExpect(status().isOk()).andExpect(jsonPath("$.role").value("OWNER"));
        update(body("New Name", PHONE_2, null, null)).andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("OWNER"))
                .andExpect(jsonPath("$.fullName").value("New Name"));
    }

    @Test
    void allFieldsAreSaved() throws Exception {
        update("{\"fullName\": \" សុខ ដារ៉ា \", \"phone\": \" 010000042 \", \"location\": \" Siem Reap \", "
                + "\"bio\": \" Line one\\r\\nLine two \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.fullName").value("សុខ ដារ៉ា"))
                .andExpect(jsonPath("$.phone").value(PHONE_2))
                .andExpect(jsonPath("$.location").value("Siem Reap"))
                .andExpect(jsonPath("$.bio").value("Line one\r\nLine two"));

        assertEquals("សុខ ដារ៉ា", column("full_name"));
        assertEquals(PHONE_2, column("phone"));
        assertEquals("Siem Reap", column("location"));
        assertEquals("Line one\r\nLine two", column("bio"));
    }

    @Test
    void missingNullAndEmptyFieldsAreCleared() throws Exception {
        for (String body : List.of("{\"fullName\": \"Sok Dara\"}", body("Sok Dara", null, null, null),
                body("Sok Dara", null, "", "  "))) {
            change("phone = '" + PHONE + "', location = 'Phnom Penh', bio = 'Hello'");

            update(body).andExpect(status().isOk());
            assertNull(column("phone"));
            assertNull(column("location"));
            assertNull(column("bio"));
        }
    }

    @Test
    void longestValuesAreSaved() throws Exception {
        update(body("ខ".repeat(100), PHONE, "ខ".repeat(150), "ខ".repeat(500))).andExpect(status().isOk());

        assertEquals("ខ".repeat(500), column("bio"));
    }

    @Test
    void wrongValuesChangeNothing() throws Exception {
        Map<String, Object> before = row();
        for (String body : List.of("", "null", "{", "[]", "{}",
                body(null, PHONE, null, null), body("  ", PHONE, null, null), body("a".repeat(101), PHONE, null, null),
                body("Sok\\u0000Dara", PHONE, null, null), body("Sok\\nDara", PHONE, null, null),
                body("Sok Dara", "", null, null), body("Sok Dara", "12345", null, null),
                body("Sok Dara", "+66812345678", null, null),
                body("Sok Dara", PHONE, "a".repeat(151), null), body("Sok Dara", PHONE, "Phnom\\nPenh", null),
                body("Sok Dara", PHONE, null, "a".repeat(501)), body("Sok Dara", PHONE, null, "one\\u0000two"),
                body("Sok Dara", PHONE, null, "one\\ttwo"))) {
            expectError(update(body), 400, "VALIDATION_FAILED");
        }
        assertEquals(before, row());
    }

    @Test
    void otherFieldsInTheBodyDoNothing() throws Exception {
        update("{\"id\": 1, \"fullName\": \"New Name\", \"phone\": \"" + PHONE + "\", \"email\": \"new@users.test\", "
                + "\"role\": \"ADMIN\", \"status\": \"SUSPENDED\", \"emailVerified\": false, "
                + "\"avatarUrl\": \"https://img.test/new.jpg\", \"password\": \"New@12345\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.role").value("TENANT"));

        Map<String, Object> row = row();
        assertEquals("New Name", row.get("full_name"));
        assertEquals(EMAIL, row.get("email"));
        assertEquals("TENANT", row.get("role"));
        assertEquals("ACTIVE", row.get("status"));
        assertEquals(true, row.get("email_verified"));
        assertEquals("https://img.test/dara.jpg", row.get("avatar_url"));
        assertEquals("not-used", row.get("password_hash"));
    }

    @Test
    void onlyANewPhoneIsNotVerified() throws Exception {
        // The same number, written another way
        update(body("New Name", "010000041", null, null)).andExpect(status().isOk());
        assertEquals(true, column("phone_verified"));

        update(body("New Name", PHONE_2, null, null)).andExpect(status().isOk());
        assertEquals(false, column("phone_verified"));

        change("phone_verified = true");
        update(body("New Name", null, null, null)).andExpect(status().isOk());
        assertEquals(false, column("phone_verified"));
    }

    @Test
    void loginWorksWithTheNewPhone() throws Exception {
        jdbc.update("update users set password_hash = ? where id = ?", passwordEncoder.encode(PASSWORD), userId);
        update(body("Sok Dara", PHONE_2, null, null)).andExpect(status().isOk());

        login(PHONE_2).andExpect(status().isOk());
        expectError(login(PHONE), 401, "LOGIN_INVALID");
    }

    @Test
    void phoneOfAnotherAccountIsTaken() throws Exception {
        long other = insertOther();
        Map<String, Object> before = row();
        for (String change : List.of("email_verified = true", "phone_verified = true", "status = 'SUSPENDED'",
                "role = 'OWNER'")) {
            jdbc.update("update users set email_verified = false, phone_verified = false, status = 'ACTIVE', "
                    + "role = 'TENANT' where id = ?", other);
            jdbc.update("update users set " + change + " where id = ?", other);

            expectError(update(body("New Name", PHONE_2, null, null)), 409, "PHONE_TAKEN");
        }
        assertEquals(before, row());
        assertEquals(PHONE_2, phoneOf(other));
    }

    @Test
    void phoneOfAnUnfinishedSignUpIsFreeAfterItsCodeExpired() throws Exception {
        long other = insertOther();
        jdbc.update("update users set email_verified = false where id = ?", other);
        jdbc.update("insert into otp_codes (user_id, purpose, channel, destination, code_hash, expires_at) "
                + "values (?, 'VERIFY_ACCOUNT', 'EMAIL', 'bopha@users.test', 'hash', now() + interval '5 minutes')",
                other);
        expectError(update(body("Sok Dara", PHONE_2, null, null)), 409, "PHONE_TAKEN");
        assertEquals(PHONE_2, phoneOf(other));

        jdbc.update("update otp_codes set expires_at = now() - interval '1 second' where user_id = ?", other);
        update(body("Sok Dara", PHONE_2, null, null)).andExpect(status().isOk());
        assertEquals(PHONE_2, column("phone"));
        assertNull(phoneOf(other));
    }

    // The holder can also have the lower id, then its row is locked first
    @Test
    void olderAccountKeepsOrLosesThePhoneToo() throws Exception {
        long newer = insertOther();
        String body = body("Bopha", PHONE, null, null);
        expectError(update(newer, body), 409, "PHONE_TAKEN");

        change("email_verified = false, phone_verified = false");
        update(newer, body).andExpect(status().isOk()).andExpect(jsonPath("$.phone").value(PHONE));
        assertNull(column("phone"));
    }

    // The second request can't see the phone yet, only the unique index stops it
    @Test
    void twoUsersSaveTheSamePhoneAtOnce() throws Exception {
        long other = TestUsers.insert(jdbc, "Keo Bopha", "TENANT");
        ExecutorService pool = Executors.newSingleThreadExecutor();
        TransactionStatus transaction = transactionManager.getTransaction(new DefaultTransactionDefinition());
        try {
            update(body("Sok Dara", PHONE_2, null, null)).andExpect(status().isOk());
            Future<ResultActions> waiting = pool.submit(() -> update(other, body("New Name", PHONE_2, null, null)));
            assertThrows(TimeoutException.class, () -> waiting.get(1, TimeUnit.SECONDS));
            transactionManager.commit(transaction);
            expectError(waiting.get(10, TimeUnit.SECONDS), 409, "PHONE_TAKEN");
        } finally {
            if (!transaction.isCompleted()) {
                transactionManager.rollback(transaction);
            }
            pool.shutdownNow();
        }
        assertEquals(PHONE_2, column("phone"));
        assertNull(phoneOf(other));
    }

    @Test
    void noLoginIs401() throws Exception {
        expectError(mockMvc.perform(get("/api/auth/me")), 401, "UNAUTHORIZED");
        expectError(mockMvc.perform(put("/api/auth/me").contentType(MediaType.APPLICATION_JSON).content("{}")),
                401, "UNAUTHORIZED");

        change("status = 'DELETED'");
        expectNoAccess(401, "UNAUTHORIZED");
    }

    @Test
    void suspendedUserIs403() throws Exception {
        change("status = 'SUSPENDED'");

        expectNoAccess(403, "ACCOUNT_SUSPENDED");
    }

    // Also when the token says TENANT, the database decides
    @Test
    void adminIs403() throws Exception {
        change("role = 'ADMIN', username = 'profile.admin', admin_role_code = 'SUPPORT'");
        expectNoAccess(403, "FORBIDDEN");

        change("status = 'SUSPENDED'");
        expectNoAccess(403, "FORBIDDEN");
    }

    private void expectNoAccess(int status, String code) throws Exception {
        Map<String, Object> before = row();
        expectError(profile(), status, code);
        expectError(update(body("New Name", PHONE_2, null, null)), status, code);
        assertEquals(before, row());
    }

    private ResultActions profile() throws Exception {
        return mockMvc.perform(get("/api/auth/me")
                .header("X-User-Id", String.valueOf(userId))
                .header("X-User-Role", "TENANT"));
    }

    private ResultActions update(String body) throws Exception {
        return update(userId, body);
    }

    private ResultActions update(long id, String body) throws Exception {
        return mockMvc.perform(put("/api/auth/me")
                .header("X-User-Id", String.valueOf(id))
                .header("X-User-Role", "TENANT")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions login(String login) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"login\":\"" + login + "\",\"password\":\"" + PASSWORD + "\"}"));
    }

    private static String body(String fullName, String phone, String location, String bio) {
        return "{\"fullName\": " + json(fullName) + ", \"phone\": " + json(phone) + ", \"location\": "
                + json(location) + ", \"bio\": " + json(bio) + "}";
    }

    private static String json(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private void expectError(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private long insertOther() {
        long id = TestUsers.insert(jdbc, "Keo Bopha", "TENANT");
        jdbc.update("update users set phone = ? where id = ?", PHONE_2, id);
        return id;
    }

    private void change(String set) {
        jdbc.update("update users set " + set + " where id = ?", userId);
    }

    private Map<String, Object> row() {
        return jdbc.queryForMap("select * from users where id = ?", userId);
    }

    private Object column(String name) {
        return row().get(name);
    }

    private String phoneOf(long id) {
        return jdbc.queryForObject("select phone from users where id = ?", String.class, id);
    }
}
