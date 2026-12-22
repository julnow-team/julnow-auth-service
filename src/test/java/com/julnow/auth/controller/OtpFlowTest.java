package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.julnow.auth.service.service.OtpSender;

// Register, then the code from the email, against the local Postgres
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OtpFlowTest {

    private static final String EMAIL = "dara@otp.test";
    private static final String PASSWORD = "Secret@123";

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

    @Value("${julnow.jwt.secret}")
    private String jwtSecret;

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
    void registerSendsACodeAndSavesOnlyItsHash() throws Exception {
        String code = register();

        assertTrue(code.matches("\\d{6}"));
        String hash = jdbc.queryForObject("select code_hash from otp_codes where destination = ?", String.class, EMAIL);
        assertNotEquals(code, hash);
        assertTrue(passwordEncoder.matches(code, hash));
    }

    @Test
    void noUserIsSavedWhenTheCodeCanNotBeSent() throws Exception {
        doThrow(new IllegalStateException("mail server is down")).when(otpSender).send(anyString(), anyString());

        expectError(postRegister(), 500, "INTERNAL_ERROR");
        assertEquals(0, jdbc.queryForObject("select count(*) from users where email = ?", Integer.class, EMAIL));
    }

    @Test
    void rightCodeVerifiesTheEmailAndReturnsAToken() throws Exception {
        String code = register();

        String body = otpVerify(" Dara@OTP.test ", code).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertTrue(emailVerified());
        assertEquals(clock.instant(), jdbc.queryForObject("select last_login_at from users where email = ?",
                Timestamp.class, EMAIL).toInstant());
        Jwt jwt = decode(JsonPath.read(body, "$.accessToken"));
        assertEquals(jdbc.queryForObject("select id from users where email = ?", String.class, EMAIL), jwt.getSubject());
        assertEquals("TENANT", jwt.getClaimAsString("role"));
    }

    @Test
    void codeWorksOnce() throws Exception {
        String code = register();
        otpVerify(EMAIL, code).andExpect(status().isOk());

        expectError(otpVerify(EMAIL, code), 401, "OTP_EXPIRED");
    }

    @Test
    void codeLivesFiveMinutes() throws Exception {
        String code = register();
        clock.plus(Duration.ofMinutes(5));
        expectError(otpVerify(EMAIL, code), 401, "OTP_EXPIRED");
        assertFalse(emailVerified());

        clock.plus(Duration.ofSeconds(-1));
        otpVerify(EMAIL, code).andExpect(status().isOk());
    }

    @Test
    void resendWaits60Seconds() throws Exception {
        register();
        clock.plus(Duration.ofSeconds(59));
        expectError(resend(EMAIL), 429, "OTP_RESEND_TOO_SOON").andExpect(header().string("Retry-After", "1"));

        clock.plus(Duration.ofSeconds(1));
        resend(EMAIL).andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresIn").value(300))
                .andExpect(jsonPath("$.resendAfter").value(60));
        verify(otpSender, times(2)).send(eq(EMAIL), anyString());
    }

    @Test
    void oldCodeIsRefusedAfterAResend() throws Exception {
        String oldCode = register();
        String newCode = resendAfterAMinute(oldCode);

        expectError(otpVerify(EMAIL, oldCode), 401, "OTP_INVALID").andExpect(jsonPath("$.attemptsLeft").value(4));
        otpVerify(EMAIL, newCode).andExpect(status().isOk());
    }

    @Test
    void newCodeHasItsOwnFiveMinutes() throws Exception {
        String oldCode = register();
        clock.plus(Duration.ofMinutes(4));
        String newCode = resendAfterAMinute(oldCode);
        clock.plus(Duration.ofMinutes(4));

        otpVerify(EMAIL, newCode).andExpect(status().isOk());
    }

    @Test
    void fiveWrongCodesLockUntilAResend() throws Exception {
        String code = register();
        for (int left = 4; left > 0; left--) {
            expectError(otpVerify(EMAIL, wrong(code)), 401, "OTP_INVALID").andExpect(jsonPath("$.attemptsLeft").value(left));
        }
        expectError(otpVerify(EMAIL, wrong(code)), 401, "OTP_LOCKED");
        expectError(otpVerify(EMAIL, code), 401, "OTP_LOCKED");

        String newCode = resendAfterAMinute(code);
        otpVerify(EMAIL, newCode).andExpect(status().isOk());
    }

    @Test
    void twoResendsAtTheSameTimeSendOneCode() throws Exception {
        register();
        clock.plus(Duration.ofSeconds(60));
        clearInvocations(otpSender);

        Callable<Integer> call = () -> resend(EMAIL).andReturn().getResponse().getStatus();
        assertEquals(List.of(200, 429), runTogether(call, call));
        verify(otpSender, times(1)).send(eq(EMAIL), anyString());
    }

    @Test
    void sameCodeAtTheSameTimeWorksOnce() throws Exception {
        String code = register();

        Callable<Integer> call = () -> otpVerify(EMAIL, code).andReturn().getResponse().getStatus();
        assertEquals(List.of(200, 401), runTogether(call, call));
    }

    @Test
    void unknownEmailGetsNoCode() throws Exception {
        resend("nobody@otp.test").andExpect(status().isOk());
        expectError(otpVerify("nobody@otp.test", "123456"), 401, "OTP_EXPIRED");

        verify(otpSender, never()).send(anyString(), anyString());
    }

    @Test
    void verifiedAndDeletedUsersGetNoCode() throws Exception {
        for (String change : List.of("email_verified = true", "status = 'DELETED'")) {
            deleteTestUsers();
            String code = register();
            jdbc.update("update users set " + change + " where email = ?", EMAIL);
            clock.plus(Duration.ofSeconds(60));
            clearInvocations(otpSender);

            resend(EMAIL).andExpect(status().isOk());
            verify(otpSender, never()).send(anyString(), anyString());
            expectError(otpVerify(EMAIL, code), 401, "OTP_EXPIRED");
        }
    }

    @Test
    void adminCodeDoesNotWorkHere() throws Exception {
        jdbc.update("insert into users (full_name, email, password_hash, role, username, admin_role_code) "
                + "values ('Otp Test', ?, ?, 'ADMIN', 'Otp.Flow', 'SUPPORT')", EMAIL, passwordEncoder.encode("Admin@123"));
        postJson("/api/admin/auth/login", "{\"login\":\"otp.flow\",\"password\":\"Admin@123\"}")
                .andExpect(status().isOk());
        String code = lastCode();
        clock.plus(Duration.ofSeconds(60));
        clearInvocations(otpSender);

        expectError(otpVerify(EMAIL, code), 401, "OTP_EXPIRED");
        resend(EMAIL).andExpect(status().isOk());
        verify(otpSender, never()).send(anyString(), anyString());
    }

    @Test
    void suspendedUserIsNotVerified() throws Exception {
        String code = register();
        jdbc.update("update users set status = 'SUSPENDED' where email = ?", EMAIL);
        clock.plus(Duration.ofSeconds(60));

        expectError(resend(EMAIL), 403, "ACCOUNT_SUSPENDED");
        expectError(otpVerify(EMAIL, wrong(code)), 401, "OTP_INVALID");
        expectError(otpVerify(EMAIL, code), 403, "ACCOUNT_SUSPENDED");
        assertFalse(emailVerified());
    }

    @Test
    void badBodyIs400() throws Exception {
        for (String code : List.of("", "12345", "1234567", "12345a")) {
            expectError(otpVerify(EMAIL, code), 400, "VALIDATION_FAILED");
        }
        expectError(otpVerify("not-an-email", "123456"), 400, "VALIDATION_FAILED");
        expectError(postJson("/api/auth/otp/verify", "{\"email\":\"" + EMAIL + "\",\"code\":\"123456\"}"),
                400, "VALIDATION_FAILED");
        expectError(resend("not-an-email"), 400, "VALIDATION_FAILED");
        expectError(postJson("/api/auth/otp/resend", "{}"), 400, "VALIDATION_FAILED");
    }

    // Registers the test user and returns the code from the email
    private String register() throws Exception {
        postRegister().andExpect(status().isCreated());
        return lastCode();
    }

    private ResultActions postRegister() throws Exception {
        return postJson("/api/auth/register",
                "{\"fullName\":\"Sok Dara\",\"email\":\"" + EMAIL + "\",\"password\":\"" + PASSWORD + "\"}");
    }

    // One time in a million the new code is the same as the old one, then the tests about the old code make no sense
    private String resendAfterAMinute(String oldCode) throws Exception {
        String newCode;
        do {
            clock.plus(Duration.ofSeconds(60));
            resend(EMAIL).andExpect(status().isOk());
            newCode = lastCode();
        } while (newCode.equals(oldCode));
        return newCode;
    }

    private String lastCode() {
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(otpSender, atLeastOnce()).send(eq(EMAIL), code.capture());
        return code.getValue();
    }

    private static String wrong(String code) {
        return code.equals("000000") ? "000001" : "000000";
    }

    private ResultActions otpVerify(String email, String code) throws Exception {
        return postJson("/api/auth/otp/verify", "{\"email\":\"" + email + "\",\"code\":\"" + code
                + "\",\"password\":\"" + PASSWORD + "\"}");
    }

    private ResultActions resend(String email) throws Exception {
        return postJson("/api/auth/otp/resend", "{\"email\":\"" + email + "\"}");
    }

    private ResultActions postJson(String path, String json) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions expectError(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    // Starts both requests together and returns the two status codes, sorted
    private List<Integer> runTogether(Callable<Integer> first, Callable<Integer> second) throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> one = pool.submit(() -> {
                start.await();
                return first.call();
            });
            Future<Integer> two = pool.submit(() -> {
                start.await();
                return second.call();
            });
            return Stream.of(one.get(), two.get()).sorted().toList();
        } finally {
            pool.shutdownNow();
        }
    }

    private boolean emailVerified() {
        return jdbc.queryForObject("select email_verified from users where email = ?", Boolean.class, EMAIL);
    }

    private Jwt decode(String token) {
        return NimbusJwtDecoder
                .withSecretKey(new SecretKeySpec(jwtSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256)
                .build()
                .decode(token);
    }

    private void deleteTestUsers() {
        jdbc.update("delete from users where email like '%@otp.test'");
    }
}
