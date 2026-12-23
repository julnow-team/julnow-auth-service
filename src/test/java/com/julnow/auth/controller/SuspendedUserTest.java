package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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

// What a suspended user can still do, and two requests for the same user at once, against the local Postgres
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SuspendedUserTest {

    private static final String EMAIL = "sok.dara@users.test";
    private static final String PHONE = "+85510000032";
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

    private long firstAdmin;
    private long secondAdmin;
    private long userId;

    @BeforeEach
    void setUp() {
        TestUsers.deleteAll(jdbc);
        firstAdmin = TestUsers.insertAdmin(jdbc, "first.admin", "SUPPORT");
        secondAdmin = TestUsers.insertAdmin(jdbc, "second.admin", "SUPPORT");
        userId = TestUsers.insert(jdbc, "Sok Dara", "TENANT");
        jdbc.update("update users set phone = ?, password_hash = ? where id = ?",
                PHONE, passwordEncoder.encode(PASSWORD), userId);
    }

    @AfterEach
    void tearDown() {
        TestUsers.deleteAll(jdbc);
    }

    @Test
    void loginStopsUntilTheUserIsActiveAgain() throws Exception {
        login(PASSWORD).andExpect(status().isOk());
        suspend(firstAdmin, "Scam").andExpect(status().isOk());

        expectError(login(PASSWORD), 403, "ACCOUNT_SUSPENDED");
        expectError(login("Wrong@123"), 401, "LOGIN_INVALID");

        reactivate(firstAdmin).andExpect(status().isOk());
        login(PASSWORD).andExpect(status().isOk());
    }

    // The old token still works at the gateway, so the headers are the same as before
    @Test
    void upgradeWithAnOldTokenStops() throws Exception {
        suspend(firstAdmin, "Scam").andExpect(status().isOk());

        expectError(mockMvc.perform(post("/api/auth/upgrade-to-owner")
                .header("X-User-Id", String.valueOf(userId))
                .header("X-User-Role", "TENANT")), 403, "ACCOUNT_SUSPENDED");
        assertEquals("TENANT", column("role"));
    }

    @Test
    void codeCanNotVerifyASuspendedAccount() throws Exception {
        setUnverified();
        register("Sok Dara", EMAIL, PHONE).andExpect(status().isCreated());
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(otpSender).send(eq(EMAIL), code.capture());
        suspend(firstAdmin, "Scam").andExpect(status().isOk());

        expectError(postJson("/api/auth/otp/verify", "{\"email\":\"" + EMAIL + "\",\"code\":\"" + code.getValue()
                + "\",\"password\":\"" + PASSWORD + "\"}"), 403, "ACCOUNT_SUSPENDED")
                .andExpect(jsonPath("$.accessToken").doesNotExist());
        assertFalse((boolean) column("email_verified"));
    }

    @Test
    void noNewCodeForASuspendedUser() throws Exception {
        suspend(firstAdmin, "Scam").andExpect(status().isOk());

        // A verified email gets the same answer as an unknown one
        resend().andExpect(status().isOk());
        setUnverified();
        expectError(resend(), 403, "ACCOUNT_SUSPENDED");
        verify(otpSender, never()).send(anyString(), anyString());
    }

    @Test
    void emailAndPhoneStayTaken() throws Exception {
        setUnverified();
        suspend(firstAdmin, "Scam").andExpect(status().isOk());

        expectError(register("New Name", EMAIL, null), 409, "EMAIL_TAKEN");
        expectError(register("New Name", "new.name@users.test", PHONE), 409, "PHONE_TAKEN");
        assertEquals("Sok Dara", column("full_name"));
        assertEquals(PHONE, column("phone"));
        assertEquals("SUSPENDED", column("status"));
    }

    @Test
    void twoAdminsSuspendTheSameUser() throws Exception {
        runWhileFirstHoldsTheRow(() -> suspend(firstAdmin, "First reason"), () -> suspend(secondAdmin, "Second reason"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        assertEquals(List.of("SUSPEND_USER"), audit("action"));
        assertEquals(List.of("First reason"), audit("detail"));
        assertEquals(List.of(firstAdmin), audit("admin_id"));
    }

    @Test
    void suspendAndReactivateAtOnceKeepsTheLastOne() throws Exception {
        runWhileFirstHoldsTheRow(() -> suspend(firstAdmin, "Scam"), () -> reactivate(secondAdmin))
                .andExpect(status().isOk());

        assertEquals("ACTIVE", column("status"));
        assertEquals(List.of("SUSPEND_USER", "REACTIVATE_USER"), audit("action"));

        suspend(firstAdmin, "Scam").andExpect(status().isOk());
        runWhileFirstHoldsTheRow(() -> reactivate(secondAdmin), () -> suspend(firstAdmin, "Scam again"))
                .andExpect(status().isOk());

        assertEquals("SUSPENDED", column("status"));
        assertEquals(List.of("SUSPEND_USER", "REACTIVATE_USER", "SUSPEND_USER", "REACTIVATE_USER", "SUSPEND_USER"),
                audit("action"));
    }

    @Test
    void registerWaitsForTheSuspendAndIsRefused() throws Exception {
        setUnverified();

        expectError(runWhileFirstHoldsTheRow(() -> suspend(firstAdmin, "Scam"),
                () -> register("New Name", EMAIL, PHONE)), 409, "EMAIL_TAKEN");
        assertEquals("SUSPENDED", column("status"));
        assertEquals("Sok Dara", column("full_name"));
    }

    @Test
    void suspendWaitsForTheRegister() throws Exception {
        setUnverified();

        runWhileFirstHoldsTheRow(() -> register("New Name", EMAIL, PHONE), () -> suspend(firstAdmin, "Scam"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.fullName").value("New Name"));
        assertEquals("SUSPENDED", column("status"));
    }

    // The first request keeps the user row locked until the second one is waiting. Returns the second answer
    private ResultActions runWhileFirstHoldsTheRow(Callable<ResultActions> first, Callable<ResultActions> second)
            throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        TransactionStatus transaction = transactionManager.getTransaction(new DefaultTransactionDefinition());
        try {
            first.call().andExpect(status().is2xxSuccessful());
            Future<ResultActions> waiting = pool.submit(second);
            assertThrows(TimeoutException.class, () -> waiting.get(1, TimeUnit.SECONDS));
            transactionManager.commit(transaction);
            return waiting.get(10, TimeUnit.SECONDS);
        } finally {
            if (!transaction.isCompleted()) {
                transactionManager.rollback(transaction);
            }
            pool.shutdownNow();
        }
    }

    private ResultActions suspend(long adminId, String reason) throws Exception {
        return change(adminId, "{\"status\": \"SUSPENDED\", \"reason\": \"" + reason + "\"}");
    }

    private ResultActions reactivate(long adminId) throws Exception {
        return change(adminId, "{\"status\": \"ACTIVE\"}");
    }

    private ResultActions change(long adminId, String body) throws Exception {
        return mockMvc.perform(patch("/api/admin/users/" + userId + "/status")
                .header("X-User-Id", String.valueOf(adminId))
                .header("X-User-Role", "ADMIN")
                .header("X-User-Permissions", "USERS_MANAGE")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions login(String password) throws Exception {
        return postJson("/api/auth/login", "{\"login\":\"" + EMAIL + "\",\"password\":\"" + password + "\"}");
    }

    private ResultActions resend() throws Exception {
        return postJson("/api/auth/otp/resend", "{\"email\":\"" + EMAIL + "\"}");
    }

    private ResultActions register(String fullName, String email, String phone) throws Exception {
        return postJson("/api/auth/register", "{\"fullName\":\"" + fullName + "\",\"email\":\"" + email
                + "\",\"phone\":" + (phone == null ? "null" : "\"" + phone + "\"")
                + ",\"password\":\"" + PASSWORD + "\"}");
    }

    private ResultActions postJson(String path, String json) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions expectError(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private void setUnverified() {
        jdbc.update("update users set email_verified = false where id = ?", userId);
    }

    private Object column(String name) {
        return jdbc.queryForMap("select * from users where id = ?", userId).get(name);
    }

    // One column of the audit rows of the user, oldest first
    private List<Object> audit(String column) {
        return jdbc.queryForList("select " + column + " from audit_logs where target_id = ? order by id", userId)
                .stream().map(row -> row.get(column)).toList();
    }
}
