package com.julnow.auth.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.julnow.auth.service.service.OtpSender;

// GET /api/admin/me against the local Postgres. The gateway headers are sent by hand here
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminMeTest {

    private static final String EMAIL = "me.admin@me.test";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private OtpSender otpSender;

    private Long adminId;

    @BeforeEach
    void setUp() {
        deleteTestUsers();
        jdbc.update("insert into users (full_name, email, password_hash, role, username, admin_role_code) "
                + "values ('Me Test', ?, 'not-used', 'ADMIN', 'Me.Admin', 'MODERATOR')", EMAIL);
        adminId = jdbc.queryForObject("select id from users where email = ?", Long.class, EMAIL);
    }

    @AfterEach
    void tearDown() {
        deleteTestUsers();
    }

    @Test
    void activeAdminGetsTheAdminObject() throws Exception {
        me(adminId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Me Test"))
                .andExpect(jsonPath("$.username").value("Me.Admin"))
                .andExpect(jsonPath("$.roleCode").value("MODERATOR"))
                .andExpect(jsonPath("$.roleName").value("Moderator"))
                .andExpect(jsonPath("$.avatarUrl").isEmpty())
                .andExpect(jsonPath("$.permissions.length()").value(5))
                .andExpect(jsonPath("$.permissions[0]").value("OVERVIEW_VIEW"));
    }

    @Test
    void suspendedAdminIs401() throws Exception {
        jdbc.update("update users set status = 'SUSPENDED' where id = ?", adminId);

        expect401(me(adminId));
    }

    @Test
    void deletedAdminIs401() throws Exception {
        jdbc.update("update users set status = 'DELETED' where id = ?", adminId);

        expect401(me(adminId));
    }

    @Test
    void expiredAdminIs401() throws Exception {
        jdbc.update("update users set account_expires_at = ? where id = ?",
                Timestamp.from(Instant.now().minus(Duration.ofDays(1))), adminId);

        expect401(me(adminId));
    }

    @Test
    void adminWithFutureExpiryPasses() throws Exception {
        jdbc.update("update users set account_expires_at = ? where id = ?",
                Timestamp.from(Instant.now().plus(Duration.ofDays(1))), adminId);

        me(adminId).andExpect(status().isOk());
    }

    @Test
    void unknownUserIs401() throws Exception {
        expect401(me(adminId + 100_000));
    }

    @Test
    void userThatIsNoLongerAdminIs401() throws Exception {
        jdbc.update("insert into users (full_name, email, password_hash, role) values ('Tenant', ?, 'x', 'TENANT')",
                "me.tenant@me.test");
        Long tenantId = jdbc.queryForObject("select id from users where email = ?", Long.class, "me.tenant@me.test");

        // Old ADMIN headers, but the database says TENANT
        expect401(me(tenantId));
    }

    private ResultActions me(Long userId) throws Exception {
        return mockMvc.perform(get("/api/admin/me")
                .header("X-User-Id", String.valueOf(userId))
                .header("X-User-Role", "ADMIN"));
    }

    private void expect401(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    private void deleteTestUsers() {
        jdbc.update("delete from users where email like '%@me.test'");
    }
}
