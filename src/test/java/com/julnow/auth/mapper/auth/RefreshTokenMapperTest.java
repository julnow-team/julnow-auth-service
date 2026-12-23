package com.julnow.auth.mapper.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.sql.Timestamp;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.julnow.auth.TestUsers;

// Runs against the local Postgres, every test is rolled back
@MybatisTest
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class RefreshTokenMapperTest {

    @Autowired
    private RefreshTokenMapper refreshTokenMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void revokeAllChangesOnlyTheOpenTokensOfTheUser() {
        long user = TestUsers.insert(jdbc, "Token User", "TENANT");
        long other = TestUsers.insert(jdbc, "Other User", "TENANT");
        TestUsers.addRefreshToken(jdbc, user, "t74x-one");
        TestUsers.addRefreshToken(jdbc, user, "t74x-two");
        TestUsers.addRefreshToken(jdbc, user, "t74x-old");
        TestUsers.addRefreshToken(jdbc, other, "t74x-other");
        Instant before = Instant.parse("2026-12-01T08:00:00Z");
        Instant now = Instant.parse("2026-12-23T08:00:00Z");
        jdbc.update("update refresh_tokens set revoked_at = ? where token_hash = 't74x-old'", Timestamp.from(before));

        refreshTokenMapper.revokeAll(user, now);

        assertEquals(Timestamp.from(now), revokedAt("t74x-one"));
        assertEquals(Timestamp.from(now), revokedAt("t74x-two"));
        assertEquals(Timestamp.from(before), revokedAt("t74x-old"));
        assertNull(revokedAt("t74x-other"));
    }

    private Timestamp revokedAt(String hash) {
        return jdbc.queryForObject("select revoked_at from refresh_tokens where token_hash = ?", Timestamp.class, hash);
    }
}
