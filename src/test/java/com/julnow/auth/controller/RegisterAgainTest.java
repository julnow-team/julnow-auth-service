package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.julnow.auth.service.service.OtpSender;

// Register with an email or phone of an account that was never verified, against the local Postgres
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RegisterAgainTest {

    private static final String EMAIL = "dara@again.test";
    private static final String OTHER = "bopha@again.test";
    private static final String PASSWORD = "Victim@123";
    private static final String ATTACKER = "Attacker@123";
    private static final String PHONE = "+85510000011";
    private static final String PHONE_2 = "+85510000012";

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
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MutableClock clock;

    @MockitoBean
    private OtpSender otpSender;

    @BeforeEach
    void setUp() {
        clock.reset();
        deleteTestUsers();
    }

    @AfterEach
    void tearDown() {
        deleteTestUsers();
    }

    @Test
    void unverifiedAccountIsReplaced() throws Exception {
        register("Old Name", EMAIL, PHONE, ATTACKER).andExpect(status().isCreated());
        Object id = user(EMAIL).get("id");
        clock.plus(Duration.ofSeconds(60));

        register("Sok Dara", "DARA@again.test", PHONE_2, PASSWORD).andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.fullName").value("Sok Dara"))
                .andExpect(jsonPath("$.phone").value(PHONE_2))
                .andExpect(jsonPath("$.emailVerified").value(false))
                .andExpect(jsonPath("$.expiresIn").value(300));

        Map<String, Object> row = user(EMAIL);
        assertEquals(id, row.get("id"));
        assertEquals("Sok Dara", row.get("full_name"));
        assertEquals(PHONE_2, row.get("phone"));
        assertTrue(passwordEncoder.matches(PASSWORD, (String) row.get("password_hash")));

        verifyOtp(EMAIL, lastCode(EMAIL), PASSWORD).andExpect(status().isOk());
        assertTrue(emailVerified());
    }

    @Test
    void attackerWhoRegistersAgainNeverGetsTheAccount() throws Exception {
        register("Sok Dara", EMAIL, null, PASSWORD).andExpect(status().isCreated());
        clock.plus(Duration.ofSeconds(60));
        register("Attacker", EMAIL, null, ATTACKER).andExpect(status().isCreated());

        // The new code goes to the victim, who types it with the password they chose
        String code = lastCode(EMAIL);
        expectError(verifyOtp(EMAIL, code, PASSWORD), 401, "PASSWORD_CHANGED");
        assertFalse(emailVerified());
        // The code is used up
        expectError(verifyOtp(EMAIL, code, ATTACKER), 401, "OTP_EXPIRED");

        clock.plus(Duration.ofSeconds(60));
        register("Sok Dara", EMAIL, null, PASSWORD).andExpect(status().isCreated());
        verifyOtp(EMAIL, lastCode(EMAIL), PASSWORD).andExpect(status().isOk());
        assertTrue(passwordEncoder.matches(PASSWORD, (String) user(EMAIL).get("password_hash")));
    }

    @Test
    void wrongCodeSaysNothingAboutThePassword() throws Exception {
        register("Sok Dara", EMAIL, null, PASSWORD).andExpect(status().isCreated());
        String wrong = lastCode(EMAIL).equals("000000") ? "000001" : "000000";

        expectError(verifyOtp(EMAIL, wrong, ATTACKER), 401, "OTP_INVALID");
    }

    @Test
    void registerAgainWaits60Seconds() throws Exception {
        register("Sok Dara", EMAIL, PHONE, PASSWORD).andExpect(status().isCreated());
        Map<String, Object> before = user(EMAIL);
        clock.plus(Duration.ofSeconds(59));
        clearInvocations(otpSender);

        expectError(register("Other", EMAIL, PHONE_2, ATTACKER), 429, "OTP_RESEND_TOO_SOON")
                .andExpect(header().string("Retry-After", "1"));
        assertEquals(before, user(EMAIL));
        verify(otpSender, never()).send(anyString(), anyString());
    }

    @Test
    void oldCodeIsRefusedAfterANewRegister() throws Exception {
        register("Sok Dara", EMAIL, null, PASSWORD).andExpect(status().isCreated());
        String oldCode = lastCode(EMAIL);
        // One time in a million the new code is the same
        do {
            clock.plus(Duration.ofSeconds(60));
            register("Sok Dara", EMAIL, null, PASSWORD).andExpect(status().isCreated());
        } while (lastCode(EMAIL).equals(oldCode));

        expectError(verifyOtp(EMAIL, oldCode, PASSWORD), 401, "OTP_INVALID");
    }

    @Test
    void otherAccountsAreNotReplaced() throws Exception {
        for (String change : List.of("email_verified = true", "phone_verified = true", "status = 'SUSPENDED'",
                "status = 'DELETED'", "role = 'OWNER'",
                "role = 'ADMIN', username = 'again.admin', admin_role_code = 'SUPPORT'")) {
            deleteTestUsers();
            insertWithoutCode(EMAIL, PHONE);
            insertWithoutCode(OTHER, null);
            jdbc.update("update users set " + change + " where email = ?", EMAIL);
            Map<String, Object> before = user(EMAIL);
            Map<String, Object> otherBefore = user(OTHER);

            expectError(register("Other", EMAIL, null, ATTACKER), 409, "EMAIL_TAKEN");
            // Its phone is taken too, for an unverified email and for a new one
            expectError(register("Other", OTHER, PHONE, ATTACKER), 409, "PHONE_TAKEN");
            expectError(register("New", "new@again.test", PHONE, ATTACKER), 409, "PHONE_TAKEN");
            assertEquals(before, user(EMAIL));
            assertEquals(otherBefore, user(OTHER));
        }
        verify(otpSender, never()).send(anyString(), anyString());
    }

    @Test
    void oldAccountWithoutACodeIsReplacedAtOnce() throws Exception {
        insertWithoutCode(EMAIL, PHONE);

        register("Sok Dara", EMAIL, PHONE, PASSWORD).andExpect(status().isCreated())
                .andExpect(jsonPath("$.phone").value(PHONE));
    }

    @Test
    void registerWithoutPhoneRemovesTheOldPhone() throws Exception {
        insertWithoutCode(EMAIL, PHONE);

        register("Sok Dara", EMAIL, null, PASSWORD).andExpect(status().isCreated());
        assertNull(user(EMAIL).get("phone"));
    }

    @Test
    void phoneMovesOnlyAfterTheCodeOfTheOtherAccountExpired() throws Exception {
        insertWithoutCode(EMAIL, PHONE_2);
        register("Bopha", OTHER, PHONE, PASSWORD).andExpect(status().isCreated());
        Map<String, Object> before = user(EMAIL);
        clock.plus(Duration.ofMinutes(5).minusSeconds(1));

        // For an unverified email and for a new one
        expectError(register("Sok Dara", EMAIL, PHONE, PASSWORD), 409, "PHONE_TAKEN");
        expectError(register("New", "new@again.test", PHONE, PASSWORD), 409, "PHONE_TAKEN");
        assertEquals(before, user(EMAIL));

        clock.plus(Duration.ofSeconds(1));
        register("Sok Dara", EMAIL, PHONE, PASSWORD).andExpect(status().isCreated());
        assertEquals(PHONE, user(EMAIL).get("phone"));
        assertNull(user(OTHER).get("phone"));
    }

    @Test
    void newEmailTakesThePhoneOfAnUnfinishedSignUp() throws Exception {
        insertWithoutCode(OTHER, PHONE);

        register("Sok Dara", EMAIL, PHONE, PASSWORD).andExpect(status().isCreated());
        assertEquals(PHONE, user(EMAIL).get("phone"));
        assertNull(user(OTHER).get("phone"));
    }

    @Test
    void nothingChangesWhenTheCodeCanNotBeSent() throws Exception {
        insertWithoutCode(EMAIL, null);
        insertWithoutCode(OTHER, PHONE);
        Map<String, Object> before = user(EMAIL);
        doThrow(new IllegalStateException("mail server is down")).when(otpSender).send(anyString(), anyString());

        expectError(register("Sok Dara", EMAIL, PHONE, PASSWORD), 500, "INTERNAL_ERROR");
        assertEquals(before, user(EMAIL));
        assertEquals(PHONE, user(OTHER).get("phone"));
    }

    @Test
    void twoRegistersAtTheSameTimeReplaceOnce() throws Exception {
        insertWithoutCode(EMAIL, null);

        List<String> codes = runTogether(() -> code(register("One", EMAIL, null, PASSWORD)),
                () -> code(register("Two", EMAIL, null, ATTACKER)));
        assertEquals(List.of("", "OTP_RESEND_TOO_SOON"), codes.stream().sorted().toList());
    }

    @Test
    void registerAndVerifyAtTheSameTime() throws Exception {
        register("Sok Dara", EMAIL, null, PASSWORD).andExpect(status().isCreated());
        String code = lastCode(EMAIL);
        clock.plus(Duration.ofSeconds(60));

        List<String> codes = runTogether(() -> code(verifyOtp(EMAIL, code, PASSWORD)),
                () -> code(register("Attacker", EMAIL, null, ATTACKER)));

        // The first one wins, never both
        if (codes.get(0).isEmpty()) {
            assertEquals("EMAIL_TAKEN", codes.get(1));
            assertTrue(passwordEncoder.matches(PASSWORD, (String) user(EMAIL).get("password_hash")));
        } else {
            assertEquals("", codes.get(1));
            assertFalse(emailVerified());
        }
    }

    @Test
    void swappingPhonesAtTheSameTimeDoesNotDeadlock() throws Exception {
        insertWithoutCode(EMAIL, PHONE);
        insertWithoutCode(OTHER, PHONE_2);

        List<String> codes = runTogether(() -> code(register("Dara", EMAIL, PHONE_2, PASSWORD)),
                () -> code(register("Bopha", OTHER, PHONE, PASSWORD)));

        // The second one waits, then its phone is free
        assertEquals(List.of("", ""), codes);
        assertEquals(PHONE_2, user(EMAIL).get("phone"));
        assertEquals(PHONE, user(OTHER).get("phone"));
    }

    // An account from before the email codes
    private void insertWithoutCode(String email, String phone) {
        jdbc.update("insert into users (full_name, email, phone, password_hash) values ('Old Name', ?, ?, 'old')",
                email, phone);
    }

    private Map<String, Object> user(String email) {
        return jdbc.queryForMap("select * from users where email = ?", email);
    }

    private boolean emailVerified() {
        return (boolean) user(EMAIL).get("email_verified");
    }

    private String lastCode(String email) {
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(otpSender, atLeastOnce()).send(eq(email), code.capture());
        return code.getValue();
    }

    private ResultActions register(String fullName, String email, String phone, String password) throws Exception {
        return postJson("/api/auth/register", "{\"fullName\":\"" + fullName + "\",\"email\":\"" + email
                + "\",\"phone\":" + (phone == null ? "null" : "\"" + phone + "\"")
                + ",\"password\":\"" + password + "\"}");
    }

    private ResultActions verifyOtp(String email, String code, String password) throws Exception {
        return postJson("/api/auth/otp/verify", "{\"email\":\"" + email + "\",\"code\":\"" + code
                + "\",\"password\":\"" + password + "\"}");
    }

    private ResultActions postJson(String path, String json) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions expectError(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    // The error code of the answer, empty for 200 and 201
    private static String code(ResultActions result) throws Exception {
        MockHttpServletResponse response = result.andReturn().getResponse();
        return response.getStatus() < 300 ? "" : JsonPath.read(response.getContentAsString(), "$.code");
    }

    // Starts both requests together and returns the two error codes in the same order
    private List<String> runTogether(Callable<String> first, Callable<String> second) throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<String> one = pool.submit(() -> {
                start.await();
                return first.call();
            });
            Future<String> two = pool.submit(() -> {
                start.await();
                return second.call();
            });
            return List.of(one.get(), two.get());
        } finally {
            pool.shutdownNow();
        }
    }

    private void deleteTestUsers() {
        jdbc.update("delete from users where email like '%@again.test'");
    }
}
