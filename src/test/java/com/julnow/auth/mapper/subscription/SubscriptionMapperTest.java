package com.julnow.auth.mapper.subscription;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.subscription.Plan;
import com.julnow.auth.model.subscription.Subscription;
import com.julnow.auth.model.user.User;

// Runs against the local Postgres, every test is rolled back
@MybatisTest
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class SubscriptionMapperTest {

    @Autowired
    private SubscriptionMapper subscriptionMapper;

    @Autowired
    private PlanMapper planMapper;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private JdbcTemplate jdbc;

    private User user;
    private final Instant now = Instant.parse("2026-12-22T08:30:00Z");

    @BeforeEach
    void setUp() {
        user = User.newTenant("Plan Test", "plan.test@julnow.test", null, "hash");
        userMapper.insert(user);
    }

    @Test
    void trialPlanComesFromTheMigration() {
        Plan plan = planMapper.findByCode(Plan.TRIAL).orElseThrow();

        assertEquals("Trial", plan.getName());
        assertEquals(14, plan.getTrialDays());
        assertTrue(planMapper.findByCode("GOLD").isEmpty());
    }

    @Test
    void trialIsSaved() {
        assertFalse(subscriptionMapper.existsByUserId(user.getId()));

        Subscription trial = insertTrial();

        assertNotNull(trial.getId());
        assertTrue(subscriptionMapper.existsByUserId(user.getId()));
        assertEquals(1, jdbc.queryForObject("select count(*) from subscriptions where user_id = ? "
                + "and plan_code = 'TRIAL' and status = 'TRIALING' and started_at = '2026-12-22T08:30:00Z' "
                + "and current_period_end = '2027-01-05T08:30:00Z'", Integer.class, user.getId()));
    }

    @Test
    void trialDaysOfThePlanSetTheEnd() {
        jdbc.update("update plans set trial_days = 30 where code = 'TRIAL'");

        assertEquals(now.plus(Duration.ofDays(30)), insertTrial().getCurrentPeriodEnd());
    }

    @Test
    void oneSubscriptionPerUser() {
        insertTrial();

        assertThrows(DuplicateKeyException.class, this::insertTrial);
    }

    private Subscription insertTrial() {
        Subscription trial = Subscription.trial(user.getId(), planMapper.findByCode(Plan.TRIAL).orElseThrow(), now);
        subscriptionMapper.insert(trial);
        return trial;
    }
}
