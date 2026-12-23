package com.julnow.auth.mapper.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.ActiveProfiles;

import com.julnow.auth.mapper.user.AdminRoleMapper;
import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.auth.OtpCode;
import com.julnow.auth.model.auth.OtpPurpose;
import com.julnow.auth.model.user.AdminRole;
import com.julnow.auth.model.user.User;

// Runs against the local Postgres, every test is rolled back
@MybatisTest
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class OtpCodeMapperTest {

    private static final String TOKEN_HASH = "a".repeat(64);

    @Autowired
    private OtpCodeMapper otpCodeMapper;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private AdminRoleMapper adminRoleMapper;

    private User admin;
    // Postgres keeps microseconds
    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

    @BeforeEach
    void setUp() {
        AdminRole support = adminRoleMapper.findByCode("SUPPORT").orElseThrow();
        admin = User.newAdmin("Otp Admin", "otp.admin", "otp.admin@julnow.test", "hash", support);
        userMapper.insert(admin);
    }

    private OtpCode insertCode(String codeHash) {
        OtpCode otp = OtpCode.adminMfa(admin, codeHash, TOKEN_HASH, now, now.plusSeconds(300));
        otpCodeMapper.insert(otp);
        return otp;
    }

    @Test
    void latestCodeComesWithItsUser() {
        insertCode("first");
        OtpCode second = insertCode("second");

        OtpCode found = otpCodeMapper.findLatestForUpdate(TOKEN_HASH).orElseThrow();

        assertEquals(second.getId(), found.getId());
        assertEquals("second", found.getCodeHash());
        assertEquals(now, found.getCreatedAt());
        assertEquals("otp.admin", found.getUser().getUsername());
        assertEquals("SUPPORT", found.getUser().getAdminRole().getCode());
    }

    @Test
    void unknownTokenIsEmpty() {
        assertTrue(otpCodeMapper.findLatestForUpdate("b".repeat(64)).isEmpty());
    }

    @Test
    void latestCodeOfAUserIsPerPurpose() {
        insertCode("mfa");
        assertTrue(otpCodeMapper.findLatestByUser(admin.getId(), OtpPurpose.VERIFY_ACCOUNT).isEmpty());

        otpCodeMapper.insert(OtpCode.verifyAccount(admin, "first", now, now.plusSeconds(300)));
        otpCodeMapper.insert(OtpCode.verifyAccount(admin, "second", now, now.plusSeconds(300)));
        insertCode("mfa again");

        OtpCode found = otpCodeMapper.findLatestByUser(admin.getId(), OtpPurpose.VERIFY_ACCOUNT).orElseThrow();
        assertEquals("second", found.getCodeHash());
        assertEquals("otp.admin@julnow.test", found.getDestination());
        assertNull(found.getMfaTokenHash());
    }

    @Test
    void deleteByUserIdKeepsTheCodesOfOthers() {
        User tenant = User.newTenant("Otp Tenant", "otp.tenant@julnow.test", null, "hash");
        userMapper.insert(tenant);
        otpCodeMapper.insert(OtpCode.verifyAccount(tenant, "first", now, now.plusSeconds(300)));
        otpCodeMapper.insert(OtpCode.verifyAccount(tenant, "second", now, now.plusSeconds(300)));
        insertCode("mfa");

        otpCodeMapper.deleteByUserId(tenant.getId());

        assertTrue(otpCodeMapper.findLatestByUser(tenant.getId(), OtpPurpose.VERIFY_ACCOUNT).isEmpty());
        assertTrue(otpCodeMapper.findLatestForUpdate(TOKEN_HASH).isPresent());
    }

    @Test
    void wrongTriesAndUsedAreSaved() {
        OtpCode otp = insertCode("code");

        otpCodeMapper.updateAttempts(otp.getId(), 3);
        otpCodeMapper.markUsed(otp.getId(), now);

        OtpCode found = otpCodeMapper.findLatestForUpdate(TOKEN_HASH).orElseThrow();
        assertEquals(3, found.getAttempts());
        assertNotNull(found.getUsedAt());
        assertEquals(now, found.getUsedAt());
    }
}
