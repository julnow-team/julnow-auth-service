package com.julnow.auth.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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

// POST /api/auth/register against the local Postgres
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RegisterFlowTest {

    private static final String EMAIL = "dara@register.test";
    private static final String PASSWORD = "Secret@123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private OtpSender otpSender;

    @BeforeEach
    void setUp() {
        deleteTestUsers();
    }

    @AfterEach
    void tearDown() {
        deleteTestUsers();
    }

    @Test
    void newUserIsATenant() throws Exception {
        register(body("Sok Dara", " Dara@Register.test ", "010000001", PASSWORD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.fullName").value("Sok Dara"))
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.phone").value("+85510000001"))
                .andExpect(jsonPath("$.role").value("TENANT"))
                .andExpect(jsonPath("$.emailVerified").value(false))
                .andExpect(jsonPath("$.expiresIn").value(300))
                .andExpect(jsonPath("$.resendAfter").value(60))
                .andExpect(content().string(not(containsString("assword"))));

        Map<String, Object> row = jdbc.queryForMap("select * from users where email = ?", EMAIL);
        assertEquals("TENANT", row.get("role"));
        assertEquals("ACTIVE", row.get("status"));
        assertEquals(false, row.get("email_verified"));
        assertTrue(passwordEncoder.matches(PASSWORD, (String) row.get("password_hash")));
    }

    @Test
    void phoneIsOptional() throws Exception {
        register(body("Dara", EMAIL, null, PASSWORD)).andExpect(status().isCreated());
        // No phone twice is not a duplicate
        register(body("Bopha", "bopha@register.test", null, PASSWORD)).andExpect(status().isCreated());
    }

    @Test
    void roleInTheBodyIsIgnored() throws Exception {
        register("{\"fullName\":\"Dara\",\"email\":\"" + EMAIL + "\",\"password\":\"" + PASSWORD
                + "\",\"role\":\"ADMIN\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("TENANT"));
    }

    @Test
    void takenEmailIs409() throws Exception {
        register(body("Dara", EMAIL, "010000001", PASSWORD)).andExpect(status().isCreated());
        jdbc.update("update users set email_verified = true where email = ?", EMAIL);

        expectError(register(body("Other", EMAIL, null, PASSWORD)), 409, "EMAIL_TAKEN");
        expectError(register(body("Other", "DARA@register.test", null, PASSWORD)), 409, "EMAIL_TAKEN");
        expectError(register(body("Other", EMAIL, "010000001", PASSWORD)), 409, "EMAIL_TAKEN");
    }

    @Test
    void takenPhoneIs409InBothFormats() throws Exception {
        register(body("Dara", EMAIL, "010000001", PASSWORD)).andExpect(status().isCreated());

        expectError(register(body("Other", "bopha@register.test", "010000001", PASSWORD)), 409, "PHONE_TAKEN");
        expectError(register(body("Other", "bopha@register.test", "+85510000001", PASSWORD)), 409, "PHONE_TAKEN");
    }

    @Test
    void deletedAccountKeepsItsEmail() throws Exception {
        register(body("Dara", EMAIL, null, PASSWORD)).andExpect(status().isCreated());
        jdbc.update("update users set status = 'DELETED' where email = ?", EMAIL);

        expectError(register(body("Dara", EMAIL, null, PASSWORD)), 409, "EMAIL_TAKEN");
    }

    @Test
    void sameEmailAtTheSameTimeMakesOneUser() throws Exception {
        String body = body("Dara", EMAIL, null, PASSWORD);

        assertEquals(List.of("", "OTP_RESEND_TOO_SOON"), runTogether(codeOf(body), codeOf(body)));
        assertEquals(1, countTestUsers());
    }

    @Test
    void samePhoneAtTheSameTimeMakesOneUser() throws Exception {
        assertEquals(List.of("", "PHONE_TAKEN"), runTogether(
                codeOf(body("Dara", EMAIL, "010000001", PASSWORD)),
                codeOf(body("Bopha", "bopha@register.test", "010000001", PASSWORD))));
        assertEquals(1, countTestUsers());
    }

    // A double tap on the button: the answer is about the email, like without a race
    @Test
    void sameEmailAndPhoneAtTheSameTimeIsAboutTheEmail() throws Exception {
        String body = body("Dara", EMAIL, "010000001", PASSWORD);

        assertEquals(List.of("", "OTP_RESEND_TOO_SOON"), runTogether(codeOf(body), codeOf(body)));
        assertEquals(1, countTestUsers());
    }

    @Test
    void badBodyIs400() throws Exception {
        List<String> bodies = List.of(
                "",
                "{}",
                body(" ", EMAIL, null, PASSWORD),
                // Postgres can not save this character
                body("Da\\u0000ra", EMAIL, null, PASSWORD),
                body("Dara", null, null, PASSWORD),
                body("Dara", "not-an-email", null, PASSWORD),
                // 125 characters, but 185 in lower case
                body("Dara", "\u0130".repeat(60) + "@" + "a".repeat(60) + ".com", null, PASSWORD),
                body("Dara", EMAIL, "12345", PASSWORD),
                body("Dara", EMAIL, "+66812345678", PASSWORD),
                body("Dara", EMAIL, null, null),
                body("Dara", EMAIL, null, "short12"),
                body("Dara", EMAIL, null, "x".repeat(73)),
                // 25 Khmer letters are 75 bytes
                body("Dara", EMAIL, null, "\u1780".repeat(25)),
                body("D".repeat(101), EMAIL, null, PASSWORD));

        for (String body : bodies) {
            expectError(register(body), 400, "VALIDATION_FAILED");
        }
        assertEquals(0, countTestUsers());
    }

    // Starts both requests together and returns the two error codes, sorted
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
            return Stream.of(one.get(), two.get()).sorted().toList();
        } finally {
            pool.shutdownNow();
        }
    }

    // The error code of the answer, empty for 201
    private Callable<String> codeOf(String body) {
        return () -> {
            MockHttpServletResponse response = register(body).andReturn().getResponse();
            return response.getStatus() == 201 ? "" : JsonPath.read(response.getContentAsString(), "$.code");
        };
    }

    private ResultActions register(String json) throws Exception {
        return mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String body(String fullName, String email, String phone, String password) {
        return "{\"fullName\":" + text(fullName) + ",\"email\":" + text(email)
                + ",\"phone\":" + text(phone) + ",\"password\":" + text(password) + "}";
    }

    private static String text(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private void expectError(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private int countTestUsers() {
        return jdbc.queryForObject("select count(*) from users where email like '%@register.test'", Integer.class);
    }

    private void deleteTestUsers() {
        jdbc.update("delete from users where email like '%@register.test'");
    }
}
