package com.julnow.auth.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import com.julnow.auth.mapper.user.AdminRoleMapper;
import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.dto.request.payment.PaymentMethodRequest;
import com.julnow.auth.model.subscription.BillingResult;
import com.julnow.auth.service.service.InvoiceService;
import com.julnow.auth.service.service.OtpSender;
import com.julnow.auth.service.service.OwnerUpgradeService;
import com.julnow.auth.service.service.PaymentMethodService;

// Runs against the local Postgres. Every test is rolled back, the deletes below too.
// Only a setval on the real sequence stays, that is just a gap in the ids
@SpringBootTest
@ActiveProfiles("test")
@Transactional
@ExtendWith(OutputCaptureExtension.class)
class DemoUserSeederTest {

    private static final String PASSWORD = "seeder-test-password";
    private static final String DEMO_EMAILS = "('owner.dara@example.com', 'owner.vuthy@example.com', "
            + "'tenant.sophea@example.com', 'tenant.bopha@example.com', 'tenant.john@example.com')";

    private static final String BILLING_EMAILS = "('owner.neang@example.com', 'owner.rithy@example.com', "
            + "'owner.sokun@example.com')";

    private static final String TEAM_EMAILS = "('duon@example.com', 'ki@example.com', 'mean@example.com', "
            + "'neak@example.com', 'pon@example.com', 'thol@example.com', 'tun@example.com', 'vy@example.com')";

    private static final String ADMIN_EMAILS = "('admin.finance@example.com', 'admin.moderator@example.com', "
            + "'admin.support@example.com')";

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private AdminRoleMapper adminRoleMapper;

    @Autowired
    private OwnerUpgradeService ownerUpgradeService;

    @Autowired
    private PaymentMethodService paymentMethodService;

    @Autowired
    private InvoiceService invoiceService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private OtpSender otpSender;

    private DemoUserSeeder seeder;

    // The laptop can have the demo users already, and other users with the ids used here
    @BeforeEach
    void removeDemoUsers() {
        String ids = "(select id from users where id between 1001 and 1030 or id between 991 and 993 "
                + "or email in " + DEMO_EMAILS + " or email in " + BILLING_EMAILS + " or email in " + TEAM_EMAILS
                + " or email in " + ADMIN_EMAILS
                + " or username in ('admin.finance', 'admin.moderator', 'admin.support'))";
        jdbc.update("delete from audit_logs where admin_id in " + ids);
        jdbc.update("delete from payments where invoice_id in (select i.id from invoices i "
                + "join subscriptions s on s.id = i.subscription_id where s.user_id in " + ids + ")");
        jdbc.update("delete from invoices where subscription_id in "
                + "(select id from subscriptions where user_id in " + ids + ")");
        jdbc.update("delete from subscriptions where user_id in " + ids);
        jdbc.update("delete from users where id in " + ids);
        seeder = new DemoUserSeeder(userMapper, adminRoleMapper, ownerUpgradeService, paymentMethodService,
                invoiceService, passwordEncoder, jdbc, PASSWORD);
    }

    @Test
    void addsVerifiedActiveUsers() {
        seeder.run(null);

        List<Map<String, Object>> users = demoUsers();
        assertEquals(5, users.size());
        for (Map<String, Object> user : users) {
            assertEquals("ACTIVE", user.get("status"));
            assertEquals(true, user.get("email_verified"));
            assertTrue(passwordEncoder.matches(PASSWORD, (String) user.get("password_hash")));
        }
        assertEquals(3, users.stream().filter(user -> "TENANT".equals(user.get("role"))).count());
        assertEquals("OWNER", roleOf(1001));
        assertEquals("OWNER", roleOf(1002));
    }

    @Test
    void addsTheTeamTenantsAndAdminsOnce() {
        addOtherAdmin("seeder.admin");

        seeder.run(null);

        List<Map<String, Object>> team = usersWithEmail(TEAM_EMAILS);
        assertEquals(List.of("duon@example.com Duon Kimay (Demo)",
                        "ki@example.com Ki Sreynith (Demo)",
                        "mean@example.com Mean Seyha (Demo)",
                        "neak@example.com Neak Pichvothanakpong (Demo)",
                        "pon@example.com Pon Somnang (Demo)",
                        "thol@example.com Thol Somengly (Demo)",
                        "tun@example.com TUN Sopheak (Demo)",
                        "vy@example.com Vy Sievyi (Demo)"),
                team.stream().map(user -> user.get("email") + " " + user.get("full_name")).sorted().toList());
        for (Map<String, Object> user : team) {
            assertEquals("TENANT", user.get("role"));
            assertDemoLogin(user);
        }
        List<Map<String, Object>> admins = usersWithEmail(ADMIN_EMAILS);
        assertEquals(List.of("admin.finance FINANCE Finance Admin (Demo)",
                        "admin.moderator MODERATOR Moderator Admin (Demo)",
                        "admin.support SUPPORT Support Admin (Demo)"),
                admins.stream().map(user -> user.get("username") + " " + user.get("admin_role_code") + " "
                        + user.get("full_name")).sorted().toList());
        for (Map<String, Object> user : admins) {
            assertEquals("ADMIN", user.get("role"));
            assertDemoLogin(user);
        }

        seeder.run(null);

        assertEquals(team, usersWithEmail(TEAM_EMAILS));
        assertEquals(admins, usersWithEmail(ADMIN_EMAILS));
    }

    // On a new database AdminSeeder must still create the Super Admin
    @Test
    void noDemoAdminBeforeTheFirstAdmin() {
        jdbc.update("update users set role = 'TENANT', username = null, admin_role_code = null where role = 'ADMIN'");

        seeder.run(null);
        assertEquals(0, usersWithEmail(ADMIN_EMAILS).size());

        new AdminSeeder(userMapper, adminRoleMapper, passwordEncoder, "seeder.super", "super@seeder.test", PASSWORD)
                .run(null);
        assertEquals("SUPER_ADMIN", jdbc.queryForObject(
                "select admin_role_code from users where username = 'seeder.super'", String.class));

        seeder.run(null);
        assertEquals(3, usersWithEmail(ADMIN_EMAILS).size());
    }

    @Test
    void takenUsernameOrEmailIsSkipped(CapturedOutput output) {
        addOtherAdmin("Admin.Finance");
        jdbc.update("insert into users (full_name, email, password_hash) "
                + "values ('Real User', 'Admin.Support@example.com', 'hash'), ('Real Duon', 'Duon@example.com', 'hash')");
        String query = "select * from users where username = 'Admin.Finance' "
                + "or full_name in ('Real User', 'Real Duon') order by id";
        List<Map<String, Object>> before = jdbc.queryForList(query);

        seeder.run(null);

        assertEquals(before, jdbc.queryForList(query));
        assertEquals(List.of("admin.moderator"), jdbc.queryForList(
                "select username from users where email in " + ADMIN_EMAILS, String.class));
        assertEquals(7, usersWithEmail(TEAM_EMAILS).size());
        assertTrue(output.getOut().contains("Username admin.finance is already taken"));
    }

    @Test
    void vuthyHasATrialOf14Days() {
        Instant before = Instant.now().minusSeconds(1);
        seeder.run(null);

        Map<String, Object> trial = demoSubscriptions().getLast();
        Instant start = ((Timestamp) trial.get("started_at")).toInstant();
        assertEquals("TRIAL", trial.get("plan_code"));
        assertEquals("TRIALING", trial.get("status"));
        assertTrue(start.isAfter(before));
        assertEquals(start.plus(Duration.ofDays(14)), endOf(trial));
    }

    // Paid with a test card, after the 14 days of the trial. The second run pays nothing
    @Test
    void daraPaysForProOnce() {
        seeder.run(null);
        Map<String, Object> dara = demoSubscriptions().getFirst();
        seeder.run(null);

        assertEquals(dara, demoSubscriptions().getFirst());
        assertEquals("PRO", dara.get("plan_code"));
        assertEquals("ACTIVE", dara.get("status"));
        assertEquals(((Timestamp) dara.get("started_at")).toInstant().plus(Duration.ofDays(44)), endOf(dara));
        assertEquals(1, jdbc.queryForObject("select count(*) from payments p join invoices i on i.id = p.invoice_id "
                + "join subscriptions s on s.id = i.subscription_id where s.user_id = 1001", Integer.class));
    }

    // The three owners of the billing demo. A second start puts them back, whatever the job or the owner did
    @Test
    void billingOwnersAreDueAfterEveryStart() {
        seeder.run(null);
        expectBillingOwners();

        assertEquals(BillingResult.CHARGED, invoiceService.billOwner(991L));
        assertEquals(BillingResult.FAILED, invoiceService.billOwner(992L));
        assertEquals(BillingResult.EXPIRED, invoiceService.billOwner(993L));
        long card = paymentMethodService.add(993L, new PaymentMethodRequest("4242424242424242", 12, 2099)).id();
        invoiceService.pay(993L, invoiceService.checkout(993L, "STARTER").id(), card);
        assertEquals(List.of("ACTIVE", "PAST_DUE", "ACTIVE"), billingOwners("status"));

        seeder.run(null);
        expectBillingOwners();
    }

    private void expectBillingOwners() {
        assertEquals(List.of("ACTIVE", "ACTIVE", "PAST_DUE"), billingOwners("status"));
        assertEquals(List.of("STARTER", "STARTER", "STARTER"), billingOwners("plan_code"));
        assertEquals(List.of("4242", "9995", "9995"), jdbc.queryForList("select last4 from payment_methods "
                + "where is_default and user_id between 991 and 993 order by user_id", String.class));
        assertEquals(3, jdbc.queryForObject("select count(*) from subscriptions where user_id between 991 and 993 "
                + "and current_period_end < now() and (grace_until is null or grace_until < now())", Integer.class));
        assertEquals(List.of(993L), jdbc.queryForList("select s.user_id from invoices i join subscriptions s "
                + "on s.id = i.subscription_id where i.status = 'PENDING' and i.attempt_count = 3 "
                + "and s.user_id between 991 and 993", Long.class));
    }

    private List<String> billingOwners(String column) {
        return jdbc.queryForList("select " + column + " from subscriptions where user_id between 991 and 993 "
                + "order by user_id", String.class);
    }

    // Like the laptops that have the demo data from before
    @Test
    void daraMovesFromTheOldTrialToPro() {
        seeder.run(null);
        jdbc.update("update subscriptions set plan_code = 'TRIAL', status = 'TRIALING' where user_id = 1001");

        seeder.run(null);

        assertEquals("PRO", demoSubscriptions().getFirst().get("plan_code"));
    }

    @Test
    void everyRunStartsTheTrialAgain() {
        seeder.run(null);
        endTrialsOn("2027-01-06T08:00:00Z");
        List<Map<String, Object>> users = demoUsers();

        seeder.run(null);

        List<Map<String, Object>> trials = demoSubscriptions();
        assertEquals(2, trials.size());
        Map<String, Object> trial = trials.getLast();
        Instant start = ((Timestamp) trial.get("started_at")).toInstant();
        assertTrue(Duration.between(start, Instant.now()).abs().toMinutes() < 5);
        assertEquals(start.plus(Duration.ofDays(14)), endOf(trial));
        assertEquals("TRIAL", trial.get("plan_code"));
        assertEquals("TRIALING", trial.get("status"));
        assertEquals(users, demoUsers());
    }

    @Test
    void otherPlansAndStatusesAreNotChanged() {
        seeder.run(null);
        endTrialsOn("2027-01-06T08:00:00Z");
        for (String change : List.of("plan_code = 'TRIAL', status = 'ACTIVE'", "plan_code = 'TRIAL', status = 'PAST_DUE'",
                "plan_code = 'TRIAL', status = 'CANCELLED'", "plan_code = 'TRIAL', status = 'EXPIRED'",
                "plan_code = 'PRO', status = 'ACTIVE'", "plan_code = 'PRO', status = 'TRIALING'")) {
            jdbc.update("update subscriptions set " + change + " where user_id in (1001, 1002)");
            List<Map<String, Object>> before = demoSubscriptions();

            seeder.run(null);

            assertEquals(before, demoSubscriptions());
        }
    }

    // A real user with a demo id, a demo email with another id, and a normal owner
    @Test
    void trialsOfOtherUsersAreNotChanged() {
        moveSequenceAway();
        jdbc.update("insert into users (id, full_name, email, password_hash, role) overriding system value values "
                + "(1001, 'Real User', 'real@seeder.test', 'hash', 'OWNER'), "
                + "(1005, 'Vuthy', 'owner.vuthy@example.com', 'hash', 'OWNER'), "
                + "(1006, 'Normal Owner', 'normal@seeder.test', 'hash', 'OWNER')");
        jdbc.update("insert into subscriptions (user_id, plan_code, status, started_at, current_period_end) "
                + "select id, 'TRIAL', 'TRIALING', '2026-12-23T08:00:00Z', '2027-01-06T08:00:00Z' from users "
                + "where id in (1001, 1005, 1006)");
        String query = "select * from subscriptions where user_id between 1001 and 1006 order by user_id";
        List<Map<String, Object>> before = jdbc.queryForList(query);

        seeder.run(null);

        assertEquals(3, before.size());
        assertEquals(before, jdbc.queryForList(query));
    }

    @Test
    void secondRunKeepsWhatChanged() {
        seeder.run(null);
        jdbc.update("update users set password_hash = 'changed', status = 'SUSPENDED' where id = 1001");
        jdbc.update("update users set password_hash = 'changed', status = 'SUSPENDED' "
                + "where email = 'tenant.bopha@example.com'");
        jdbc.update("update subscriptions set status = 'EXPIRED', started_at = '2026-01-01T00:00:00Z', "
                + "current_period_end = '2026-01-15T00:00:00Z' where user_id = 1001");
        List<Map<String, Object>> users = demoUsers();
        Map<String, Object> ended = demoSubscriptions().getFirst();

        seeder.run(null);

        assertEquals(users, demoUsers());
        assertEquals(ended, demoSubscriptions().getFirst());
    }

    @Test
    void idOfAnotherUserIsNotOverwritten(CapturedOutput output) {
        jdbc.update("insert into users (id, full_name, email, password_hash) overriding system value "
                + "values (1001, 'Real User', 'real@seeder.test', 'hash')");
        Map<String, Object> before = jdbc.queryForMap("select * from users where id = 1001");

        seeder.run(null);

        assertEquals(before, jdbc.queryForMap("select * from users where id = 1001"));
        assertEquals(4, demoUsers().size());
        assertEquals(1, demoSubscriptions().size());
        assertTrue(output.getOut().contains("User id 1001 is already taken"));
    }

    @Test
    void ownerWithAnotherIdIsOnlyLogged(CapturedOutput output) {
        moveSequenceAway();
        jdbc.update("insert into users (id, full_name, email, password_hash) overriding system value "
                + "values (1005, 'Dara', 'Owner.Dara@example.com', 'hash')");
        Map<String, Object> before = jdbc.queryForMap("select * from users where id = 1005");

        seeder.run(null);

        assertEquals(before, jdbc.queryForMap("select * from users where id = 1005"));
        assertEquals(0, jdbc.queryForObject("select count(*) from users where id = 1001", Integer.class));
        assertTrue(output.getOut().contains("owner.dara@example.com has id 1005, not 1001"));
    }

    // ALTER SEQUENCE is rolled back too, a plain setval would not be
    @Test
    void newUsersNeverGetTheFixedIds() {
        jdbc.execute("alter sequence users_id_seq restart with 1");

        seeder.run(null);

        assertTrue(jdbc.queryForObject("select nextval('users_id_seq')", Long.class) > 1002);
    }

    @Test
    void sequenceNeverGoesBack() {
        jdbc.execute("alter sequence users_id_seq restart with 900000");

        seeder.run(null);

        assertTrue(jdbc.queryForObject("select nextval('users_id_seq')", Long.class) > 900000);
    }

    @Test
    void onlyInTheDevProfile() {
        assertEquals(1, seedersWith("dev"));
        assertEquals(0, seedersWith(""));
        assertEquals(0, seedersWith("test"));
        assertEquals(0, seedersWith("staging"));
        assertEquals(0, seedersWith("prod"));
        assertEquals(0, seedersWith("dev,prod"));
        assertEquals(0, seedersWith("dev,staging"));
    }

    @Test
    void demoPasswordIsNotTheAdminPassword() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application-dev.yaml"));
        Properties dev = yaml.getObject();

        assertNotNull(dev.getProperty("julnow.demo.password"));
        assertNotEquals(dev.getProperty("julnow.admin.password"), dev.getProperty("julnow.demo.password"));
    }

    private List<Map<String, Object>> demoUsers() {
        return jdbc.queryForList("select * from users where email in " + DEMO_EMAILS + " order by id");
    }

    private List<Map<String, Object>> usersWithEmail(String emails) {
        return jdbc.queryForList("select * from users where email in " + emails + " order by id");
    }

    // On a new database the seeder would reach the ids used in the test. Rolled back like the rest
    private void moveSequenceAway() {
        jdbc.execute("alter sequence users_id_seq restart with 900001");
    }

    // An admin that is not from the seeder
    private void addOtherAdmin(String username) {
        jdbc.update("insert into users (full_name, email, password_hash, role, username, admin_role_code) "
                + "values ('Other Admin', 'other.admin@seeder.test', 'hash', 'ADMIN', ?, 'SUPPORT')", username);
    }

    private void assertDemoLogin(Map<String, Object> user) {
        assertEquals("ACTIVE", user.get("status"));
        assertEquals(true, user.get("email_verified"));
        assertTrue(passwordEncoder.matches(PASSWORD, (String) user.get("password_hash")));
    }

    private List<Map<String, Object>> demoSubscriptions() {
        return jdbc.queryForList("select * from subscriptions where user_id in (1001, 1002) order by user_id");
    }

    private static Instant endOf(Map<String, Object> subscription) {
        return ((Timestamp) subscription.get("current_period_end")).toInstant();
    }

    private void endTrialsOn(String end) {
        jdbc.update("update subscriptions set started_at = '2026-12-23T08:00:00Z', current_period_end = ? "
                + "where user_id in (1001, 1002)", Timestamp.from(Instant.parse(end)));
    }

    private String roleOf(long id) {
        return jdbc.queryForObject("select role from users where id = ?", String.class, id);
    }

    private static int seedersWith(String profiles) {
        int[] found = new int[1];
        new ApplicationContextRunner()
                .withPropertyValues("spring.profiles.active=" + profiles, "julnow.demo.password=" + PASSWORD)
                .withBean(UserMapper.class, () -> mock(UserMapper.class))
                .withBean(AdminRoleMapper.class, () -> mock(AdminRoleMapper.class))
                .withBean(OwnerUpgradeService.class, () -> mock(OwnerUpgradeService.class))
                .withBean(PaymentMethodService.class, () -> mock(PaymentMethodService.class))
                .withBean(InvoiceService.class, () -> mock(InvoiceService.class))
                .withBean(PasswordEncoder.class, () -> mock(PasswordEncoder.class))
                .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
                .withUserConfiguration(DemoUserSeeder.class)
                .run(context -> found[0] = context.getBeansOfType(DemoUserSeeder.class).size());
        return found[0];
    }
}
