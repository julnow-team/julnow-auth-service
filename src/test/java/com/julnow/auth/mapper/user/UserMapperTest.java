package com.julnow.auth.mapper.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.ActiveProfiles;

import com.julnow.auth.model.user.AdminRole;
import com.julnow.auth.model.user.Permission;
import com.julnow.auth.model.user.Role;
import com.julnow.auth.model.user.User;
import com.julnow.auth.model.user.UserStatus;

// Runs against the local Postgres, every test is rolled back.
// Flyway runs first, so the tables exist even on a new database.
@MybatisTest
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class UserMapperTest {

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private AdminRoleMapper adminRoleMapper;

    private User admin;

    @BeforeEach
    void setUp() {
        AdminRole moderator = adminRoleMapper.findByCode("MODERATOR").orElseThrow();
        admin = User.newAdmin("Test Admin", "Mapper.Admin", "Mapper.Admin@Julnow.test", "hash", moderator);
        userMapper.insert(admin);
    }

    @Test
    void insertSetsTheId() {
        assertNotNull(admin.getId());
    }

    @Test
    void usernameIgnoresCase() {
        for (String login : new String[] {"mapper.admin", "Mapper.Admin", "MAPPER.ADMIN"}) {
            User user = userMapper.findByLogin(login).orElseThrow();
            // Shown as it was created
            assertEquals("Mapper.Admin", user.getUsername());
        }
    }

    @Test
    void emailIgnoresCase() {
        assertTrue(userMapper.findByLogin("mapper.admin@julnow.test").isPresent());
        assertTrue(userMapper.findByLogin("MAPPER.ADMIN@JULNOW.TEST").isPresent());
    }

    @Test
    void unknownLoginIsEmpty() {
        assertTrue(userMapper.findByLogin("nobody").isEmpty());
        assertTrue(userMapper.findByLogin("nobody@julnow.test").isEmpty());
    }

    @Test
    void userComesWithAllFields() {
        User user = userMapper.findById(admin.getId()).orElseThrow();

        assertEquals("Test Admin", user.getFullName());
        assertEquals("hash", user.getPasswordHash());
        assertEquals(Role.ADMIN, user.getRole());
        assertEquals(UserStatus.ACTIVE, user.getStatus());
        assertTrue(user.isEmailVerified());
        assertFalse(user.isPhoneVerified());
        assertNull(user.getAccountExpiresAt());
        assertNotNull(user.getCreatedAt());
    }

    @Test
    void adminRoleComesWithItsPermissions() {
        User user = userMapper.findByLogin("mapper.admin").orElseThrow();

        assertEquals("MODERATOR", user.getAdminRole().getCode());
        assertEquals("Moderator", user.getAdminRole().getName());
        assertEquals(Set.of(Permission.OVERVIEW_VIEW, Permission.USERS_VIEW, Permission.LISTINGS_VIEW,
                Permission.LISTINGS_MODERATE, Permission.REPORTS_MANAGE), user.getAdminRole().getPermissions());
    }

    @Test
    void superAdminHasAllPermissions() {
        AdminRole superAdmin = adminRoleMapper.findByCode(AdminRole.SUPER_ADMIN).orElseThrow();

        assertTrue(superAdmin.isSystem());
        assertEquals(EnumSet.allOf(Permission.class), superAdmin.getPermissions());
    }

    @Test
    void existsByRole() {
        assertTrue(userMapper.existsByRole(Role.ADMIN));
    }

    @Test
    void tenantIsSavedWithPhone() {
        User tenant = User.newTenant("Test Tenant", "mapper.tenant@julnow.test", "+85510000001", "hash");
        userMapper.insert(tenant);

        User user = userMapper.findById(tenant.getId()).orElseThrow();
        assertEquals("+85510000001", user.getPhone());
        assertEquals(Role.TENANT, user.getRole());
        assertEquals(UserStatus.ACTIVE, user.getStatus());
        assertFalse(user.isEmailVerified());
        assertNull(user.getAdminRole());
    }

    @Test
    void findByPhone() {
        User tenant = User.newTenant("Test Tenant", "mapper.tenant@julnow.test", "+85510000001", "hash");
        userMapper.insert(tenant);

        assertEquals(tenant.getId(), userMapper.findByPhone("+85510000001").orElseThrow().getId());
        assertTrue(userMapper.findByPhone("+85510000002").isEmpty());
    }

    @Test
    void replaceUnverifiedAndClearPhone() {
        User tenant = User.newTenant("Old Name", "mapper.tenant@julnow.test", "+85510000001", "old");
        userMapper.insert(tenant);

        userMapper.replaceUnverified(tenant.getId(), "New Name", "+85510000002", "new");
        User user = userMapper.findById(tenant.getId()).orElseThrow();
        assertEquals("New Name", user.getFullName());
        assertEquals("+85510000002", user.getPhone());
        assertEquals("new", user.getPasswordHash());
        assertEquals("mapper.tenant@julnow.test", user.getEmail());

        userMapper.clearPhone(tenant.getId());
        assertNull(userMapper.findById(tenant.getId()).orElseThrow().getPhone());

        userMapper.replaceUnverified(tenant.getId(), "No Phone", null, "new");
        assertNull(userMapper.findById(tenant.getId()).orElseThrow().getPhone());
    }

    @Test
    void updateProfileCanClearThePhone() {
        User tenant = User.newTenant("Old Name", "mapper.tenant@julnow.test", "+85510000001", "hash");
        userMapper.insert(tenant);

        userMapper.updateProfile(tenant.getId(), "New Name", "+85510000002", "Phnom Penh", "Hello");
        User user = userMapper.findById(tenant.getId()).orElseThrow();
        assertEquals("New Name", user.getFullName());
        assertEquals("+85510000002", user.getPhone());
        assertEquals("Phnom Penh", user.getLocation());
        assertEquals("Hello", user.getBio());

        userMapper.updateProfile(tenant.getId(), "New Name", null, null, null);
        user = userMapper.findById(tenant.getId()).orElseThrow();
        assertNull(user.getPhone());
        assertNull(user.getLocation());
        assertNull(user.getBio());
        assertEquals("mapper.tenant@julnow.test", user.getEmail());
    }

    @Test
    void anonymizeChangesOnlyOneUser() {
        User tenant = User.newTenant("Old Name", "mapper.tenant@julnow.test", "+85510000001", "old");
        User other = User.newTenant("Other Name", "mapper.other@julnow.test", "+85510000002", "other");
        userMapper.insert(tenant);
        userMapper.insert(other);

        userMapper.anonymize(tenant.getId(), "deleted@deleted.invalid", "new");

        User user = userMapper.findById(tenant.getId()).orElseThrow();
        assertEquals(UserStatus.DELETED, user.getStatus());
        assertEquals("Deleted user", user.getFullName());
        assertEquals("deleted@deleted.invalid", user.getEmail());
        assertEquals("new", user.getPasswordHash());
        assertNull(user.getPhone());
        assertEquals("Other Name", userMapper.findById(other.getId()).orElseThrow().getFullName());
    }

    @Test
    void lockedUserComesWithoutTheAdminRole() {
        User user = userMapper.findByIdForUpdate(admin.getId()).orElseThrow();

        assertEquals("Mapper.Admin", user.getUsername());
        assertEquals(Role.ADMIN, user.getRole());
        assertNull(user.getAdminRole());
        assertTrue(userMapper.findByIdForUpdate(-1L).isEmpty());
    }

    @Test
    void markEmailVerified() {
        User tenant = User.newTenant("Test Tenant", "mapper.tenant@julnow.test", null, "hash");
        userMapper.insert(tenant);

        userMapper.markEmailVerified(tenant.getId());

        assertTrue(userMapper.findById(tenant.getId()).orElseThrow().isEmailVerified());
    }

    @Test
    void updateRole() {
        User tenant = User.newTenant("Role Test", "role.test@julnow.test", null, "hash");
        userMapper.insert(tenant);

        userMapper.updateRole(tenant.getId(), Role.OWNER);

        assertEquals(Role.OWNER, userMapper.findById(tenant.getId()).orElseThrow().getRole());
    }

    @Test
    void updateStatus() {
        userMapper.updateStatus(admin.getId(), UserStatus.SUSPENDED);

        assertEquals(UserStatus.SUSPENDED, userMapper.findById(admin.getId()).orElseThrow().getStatus());
    }

    @Test
    void updateLastLogin() {
        // Postgres keeps microseconds
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

        userMapper.updateLastLogin(admin.getId(), now);

        assertEquals(now, userMapper.findById(admin.getId()).orElseThrow().getLastLoginAt());
    }
}
