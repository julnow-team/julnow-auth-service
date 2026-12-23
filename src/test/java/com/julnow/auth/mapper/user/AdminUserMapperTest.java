package com.julnow.auth.mapper.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.julnow.auth.TestUsers;
import com.julnow.auth.model.subscription.BillingStatus;
import com.julnow.auth.model.subscription.PlanFilter;
import com.julnow.auth.model.subscription.SubscriptionStatus;
import com.julnow.auth.model.user.Role;
import com.julnow.auth.model.user.UserFilter;
import com.julnow.auth.model.user.UserListItem;
import com.julnow.auth.model.user.UserStats;
import com.julnow.auth.model.user.UserStatus;
import com.julnow.auth.model.user.UserTrust;

// Runs against the local Postgres, every test is rolled back.
// The database has other users too, so the names here start with "T74x" and the tests search for it
@MybatisTest
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class AdminUserMapperTest {

    private static final String MINE = "T74x";

    @Autowired
    private AdminUserMapper adminUserMapper;

    @Autowired
    private JdbcTemplate jdbc;

    private long tenant;
    private long owner;
    private long admin;

    @BeforeEach
    void addUsers() {
        tenant = TestUsers.insert(jdbc, "T74x Tenant", "TENANT");
        owner = TestUsers.insert(jdbc, "T74x Owner", "OWNER");
        admin = TestUsers.insertAdmin(jdbc, "list.admin", "SUPPORT");
    }

    @Test
    void deletedUsersAreNeverInTheResult() {
        set(tenant, "status = 'DELETED'");

        assertEquals(List.of(admin, owner), find(MINE));
        assertTrue(adminUserMapper.findById(tenant).isEmpty());
    }

    @Test
    void filterByRoleAndStatus() {
        set(owner, "status = 'SUSPENDED'");

        assertEquals(List.of(tenant), find(new UserFilter(MINE, Role.TENANT, null, null, null, null)));
        assertEquals(List.of(owner), find(new UserFilter(MINE, Role.OWNER, null, null, null, null)));
        assertEquals(List.of(admin), find(new UserFilter(MINE, Role.ADMIN, null, null, null, null)));
        assertEquals(List.of(admin, tenant), find(new UserFilter(MINE, null, UserStatus.ACTIVE, null, null, null)));
        assertEquals(List.of(owner), find(new UserFilter(MINE, null, UserStatus.SUSPENDED, null, null, null)));
        // Two filters together
        assertEquals(List.of(), find(new UserFilter(MINE, Role.TENANT, UserStatus.SUSPENDED, null, null, null)));
    }

    @Test
    void keywordIsPartOfTheNameOrTheEmail() {
        long khmer = TestUsers.insert(jdbc, "T74x សុខ ដារ៉ា", "Khmer.T74x@users.test", "TENANT");

        assertEquals(List.of(khmer), find("ដារ៉ា"));
        assertEquals(List.of(khmer), find("KHMER.T74X@USERS"));
        assertEquals(List.of(owner), find(" t74X own "));
        assertEquals(List.of(khmer), find("khmer\0.t74x"));
        assertEquals(List.of(), find("T74x Nobody"));
    }

    @Test
    void specialCharactersAreNormalText() {
        long percent = TestUsers.insert(jdbc, "T74x 50% off", "percent@users.test", "TENANT");
        TestUsers.insert(jdbc, "T74x 501 off", "number@users.test", "TENANT");
        long underscore = TestUsers.insert(jdbc, "T74x a_b", "underscore@users.test", "TENANT");
        TestUsers.insert(jdbc, "T74x acb", "letter@users.test", "TENANT");
        long backslash = TestUsers.insert(jdbc, "T74x c\\d", "backslash@users.test", "TENANT");

        assertEquals(List.of(percent), find("T74x 50%"));
        assertEquals(List.of(underscore), find("T74x a_b"));
        assertEquals(List.of(backslash), find("T74x c\\"));
    }

    @Test
    void newestFirstAndThenById() {
        jdbc.update("update users set created_at = '2026-12-01T08:00:00Z' where id in (?, ?)", tenant, owner);
        set(admin, "created_at = '2026-12-02T08:00:00Z'");

        // Two users with the same time are on two pages
        assertEquals(List.of(admin, owner), page(2, 0));
        assertEquals(List.of(tenant), page(2, 2));
        assertEquals(List.of(), page(2, 4));
    }

    @Test
    void allFieldsOfARow() {
        long subscription = TestUsers.addSubscription(jdbc, owner, "PRO", "PAST_DUE");
        TestUsers.addInvoice(jdbc, subscription, "PENDING", "2026-12-01T08:00:00Z");
        jdbc.update("update subscriptions set grace_until = '2027-01-03T00:00:00Z' where id = ?", subscription);
        set(owner, "phone = '+85510000031', avatar_url = 'https://img.test/1.jpg', "
                + "last_login_at = '2026-12-02T08:00:00Z', created_at = '2026-12-01T08:00:00Z'");

        UserListItem user = item(owner);

        assertEquals("T74x Owner", user.getFullName());
        assertEquals("t74x.owner@users.test", user.getEmail());
        assertEquals("+85510000031", user.getPhone());
        assertEquals("https://img.test/1.jpg", user.getAvatarUrl());
        assertEquals(Role.OWNER, user.getRole());
        assertEquals(UserStatus.ACTIVE, user.getStatus());
        assertEquals(UserTrust.VERIFIED, user.getTrust());
        assertEquals("PRO", user.getPlanCode());
        assertEquals("Pro", user.getPlanName());
        assertEquals(SubscriptionStatus.PAST_DUE, user.getPlanStatus());
        assertEquals(Instant.parse("2026-12-31T00:00:00Z"), user.getPlanEndsAt());
        assertEquals(Instant.parse("2027-01-03T00:00:00Z"), user.getPlanGraceUntil());
        assertEquals(BillingStatus.PAST_DUE, user.getBilling());
        assertEquals(Instant.parse("2026-12-02T08:00:00Z"), user.getLastLoginAt());
        assertEquals(Instant.parse("2026-12-01T08:00:00Z"), user.getCreatedAt());
    }

    @Test
    void filterByPlan() {
        long starter = TestUsers.insert(jdbc, "T74x Starter", "OWNER");
        long pro = TestUsers.insert(jdbc, "T74x Pro", "OWNER");
        TestUsers.addSubscription(jdbc, owner, "TRIAL", "TRIALING");
        TestUsers.addSubscription(jdbc, starter, "STARTER", "ACTIVE");
        TestUsers.addSubscription(jdbc, pro, "PRO", "ACTIVE");

        assertEquals(List.of(owner), find(byPlan(PlanFilter.TRIAL)));
        assertEquals(List.of(starter), find(byPlan(PlanFilter.STARTER)));
        assertEquals(List.of(pro), find(byPlan(PlanFilter.PRO)));
        assertEquals(List.of(admin, tenant), find(byPlan(PlanFilter.NONE)));
        assertNull(item(tenant).getPlanCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"OPEN", "REVIEWING", "ESCALATED"})
    void openReportMakesTheUserFlagged(String status) {
        TestUsers.addReport(jdbc, owner, "USER", tenant, status);
        TestUsers.addReport(jdbc, owner, "USER", tenant, status);

        assertEquals(UserTrust.FLAGGED, item(tenant).getTrust());
        // Two reports, still one row
        assertEquals(List.of(tenant), find(byTrust(UserTrust.FLAGGED)));
        assertEquals(List.of(owner), find(byTrust(UserTrust.VERIFIED)));
    }

    @Test
    void closedReportAndReportOnAListingDoNotCount() {
        TestUsers.addReport(jdbc, owner, "USER", tenant, "RESOLVED");
        TestUsers.addReport(jdbc, owner, "USER", tenant, "DISMISSED");
        // A listing with the same id as the user
        TestUsers.addReport(jdbc, owner, "LISTING", tenant, "OPEN");

        assertEquals(UserTrust.VERIFIED, item(tenant).getTrust());
        assertEquals(List.of(), find(byTrust(UserTrust.FLAGGED)));
    }

    @ParameterizedTest
    @CsvSource({"true,false,VERIFIED", "false,true,VERIFIED", "true,true,VERIFIED", "false,false,UNVERIFIED"})
    void emailOrPhoneMakesTheUserVerified(boolean email, boolean phone, UserTrust trust) {
        jdbc.update("update users set email_verified = ?, phone_verified = ? where id = ?", email, phone, tenant);

        assertEquals(trust, item(tenant).getTrust());
        assertTrue(find(byTrust(trust)).contains(tenant));
    }

    @Test
    void adminHasNoTrust() {
        TestUsers.addReport(jdbc, owner, "USER", admin, "OPEN");

        assertNull(item(admin).getTrust());
        for (UserTrust trust : UserTrust.values()) {
            assertFalse(find(byTrust(trust)).contains(admin));
        }
    }

    @ParameterizedTest
    @CsvSource({
            "PAID,ACTIVE,PAID",
            "PAID,PAST_DUE,PAID",
            "FAILED,ACTIVE,FAILED",
            "FAILED,PAST_DUE,FAILED",
            "PENDING,TRIALING,UNPAID",
            "PENDING,PAST_DUE,PAST_DUE",
            "REFUNDED,ACTIVE,",
            ",TRIALING,"
    })
    void billingComesFromTheInvoice(String invoice, String subscriptionStatus, BillingStatus billing) {
        long subscription = TestUsers.addSubscription(jdbc, owner, "PRO", subscriptionStatus);
        if (invoice != null) {
            TestUsers.addInvoice(jdbc, subscription, invoice, "2026-12-01T08:00:00Z");
        }

        assertEquals(billing, item(owner).getBilling());
        for (BillingStatus filter : BillingStatus.values()) {
            assertEquals(filter == billing ? List.of(owner) : List.of(), find(byBilling(filter)));
        }
    }

    @Test
    void onlyTheNewestInvoiceCounts() {
        long subscription = TestUsers.addSubscription(jdbc, owner, "PRO", "ACTIVE");
        // The newest one is not the last insert
        TestUsers.addInvoice(jdbc, subscription, "PAID", "2026-12-20T08:00:00Z");
        TestUsers.addInvoice(jdbc, subscription, "FAILED", "2026-12-01T08:00:00Z");

        assertEquals(BillingStatus.PAID, item(owner).getBilling());
        assertEquals(List.of(owner), find(byBilling(BillingStatus.PAID)));
        assertEquals(List.of(), find(byBilling(BillingStatus.FAILED)));
    }

    @Test
    void statsLeaveOutDeletedUsers() {
        TestUsers.addSubscription(jdbc, owner, "PRO", "ACTIVE");
        Instant now = Instant.now();
        UserStats before = adminUserMapper.countStats(now);

        set(owner, "status = 'DELETED'");
        set(tenant, "status = 'SUSPENDED'");
        // Another time, or MyBatis answers from its cache
        UserStats after = adminUserMapper.countStats(now.plusSeconds(1));

        assertEquals(before.getTotal() - 1, after.getTotal());
        assertEquals(before.getOwners() - 1, after.getOwners());
        assertEquals(before.getPaid() - 1, after.getPaid());
        assertEquals(before.getTenants(), after.getTenants());
        assertEquals(before.getSuspended() + 1, after.getSuspended());
    }

    @Test
    void statsBeforeCountsOnlyOlderUsers() {
        // No real user is this old
        set(tenant, "created_at = '1999-12-31T00:00:00Z'");
        set(owner, "created_at = '2000-01-02T00:00:00Z'");

        UserStats stats = adminUserMapper.countStats(Instant.parse("2000-01-01T00:00:00Z"));

        assertEquals(1, stats.getTotalBefore());
        assertEquals(1, stats.getTenantsBefore());
        assertEquals(0, stats.getOwnersBefore());
    }

    // Postgres stops the transaction after an error, so each value is its own test
    @ParameterizedTest
    @CsvSource({
            "target_type,BOOKING",
            "reason,OTHER_REASON",
            "status,CLOSED",
            "action_taken,DELETE_USER"
    })
    void reportWithAnUnknownValueIsRefused(String column, String value) {
        TestUsers.addReport(jdbc, owner, "USER", tenant, "OPEN");

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("update reports set " + column + " = ? where reporter_id = ?", value, owner));
    }

    private void set(long id, String change) {
        jdbc.update("update users set " + change + " where id = ?", id);
    }

    private UserListItem item(long id) {
        return adminUserMapper.findById(id).orElseThrow();
    }

    private List<Long> find(String keyword) {
        return find(new UserFilter(keyword, null, null, null, null, null));
    }

    // The count must always match the list
    private List<Long> find(UserFilter filter) {
        List<Long> ids = ids(adminUserMapper.findAll(filter, 50, 0));
        assertEquals(ids.size(), adminUserMapper.countAll(filter));
        return ids;
    }

    private List<Long> page(int limit, long offset) {
        return ids(adminUserMapper.findAll(new UserFilter(MINE, null, null, null, null, null), limit, offset));
    }

    private static List<Long> ids(List<UserListItem> users) {
        return users.stream().map(UserListItem::getId).toList();
    }

    private static UserFilter byTrust(UserTrust trust) {
        return new UserFilter(MINE, null, null, trust, null, null);
    }

    private static UserFilter byPlan(PlanFilter plan) {
        return new UserFilter(MINE, null, null, null, plan, null);
    }

    private static UserFilter byBilling(BillingStatus billing) {
        return new UserFilter(MINE, null, null, null, null, billing);
    }
}
