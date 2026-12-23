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

import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.service.service.OtpSender;
import com.julnow.auth.service.service.OwnerUpgradeService;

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

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private OwnerUpgradeService ownerUpgradeService;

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
        String ids = "(select id from users where id between 1001 and 1010 or email in " + DEMO_EMAILS + ")";
        jdbc.update("delete from audit_logs where admin_id in " + ids);
        jdbc.update("delete from invoices where subscription_id in "
                + "(select id from subscriptions where user_id in " + ids + ")");
        jdbc.update("delete from subscriptions where user_id in " + ids);
        jdbc.update("delete from users where id in " + ids);
        seeder = new DemoUserSeeder(userMapper, ownerUpgradeService, passwordEncoder, jdbc, PASSWORD);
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
    void ownersHaveATrialOf14Days() {
        Instant before = Instant.now().minusSeconds(1);
        seeder.run(null);

        List<Map<String, Object>> trials = demoSubscriptions();
        assertEquals(2, trials.size());
        for (Map<String, Object> trial : trials) {
            Instant start = ((Timestamp) trial.get("started_at")).toInstant();
            Instant end = ((Timestamp) trial.get("current_period_end")).toInstant();
            assertEquals("TRIAL", trial.get("plan_code"));
            assertEquals("TRIALING", trial.get("status"));
            assertTrue(start.isAfter(before));
            assertEquals(start.plus(Duration.ofDays(14)), end);
        }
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
        List<Map<String, Object>> subscriptions = demoSubscriptions();

        seeder.run(null);

        assertEquals(users, demoUsers());
        assertEquals(subscriptions, demoSubscriptions());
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

    private List<Map<String, Object>> demoSubscriptions() {
        return jdbc.queryForList("select * from subscriptions where user_id in (1001, 1002) order by user_id");
    }

    private String roleOf(long id) {
        return jdbc.queryForObject("select role from users where id = ?", String.class, id);
    }

    private static int seedersWith(String profiles) {
        int[] found = new int[1];
        new ApplicationContextRunner()
                .withPropertyValues("spring.profiles.active=" + profiles, "julnow.demo.password=" + PASSWORD)
                .withBean(UserMapper.class, () -> mock(UserMapper.class))
                .withBean(OwnerUpgradeService.class, () -> mock(OwnerUpgradeService.class))
                .withBean(PasswordEncoder.class, () -> mock(PasswordEncoder.class))
                .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
                .withUserConfiguration(DemoUserSeeder.class)
                .run(context -> found[0] = context.getBeansOfType(DemoUserSeeder.class).size());
        return found[0];
    }
}
