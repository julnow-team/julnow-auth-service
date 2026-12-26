package com.julnow.auth.controller;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.julnow.auth.TestUsers;
import com.julnow.auth.client.ListingCallResult;
import com.julnow.auth.client.ListingClient;
import com.julnow.auth.model.subscription.BillingResult;
import com.julnow.auth.service.service.BillingService;
import com.julnow.auth.service.service.InvoiceService;
import com.julnow.auth.service.service.OtpSender;

// The billing job against the local Postgres, nothing is rolled back by the test
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
abstract class BillingTestBase {

    static final String GOOD = "4242";
    static final String DECLINED = "0002";
    static final String NO_FUNDS = "9995";

    @TestConfiguration
    static class ClockTestConfig {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    BillingService billingService;

    @MockitoSpyBean
    InvoiceService invoiceService;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @MockitoBean
    ListingClient listingClient;

    @MockitoBean
    private OtpSender otpSender;

    long ownerId;

    @BeforeEach
    void setUp() {
        TestUsers.deleteAll(jdbc);
        clock.reset();
        when(listingClient.pause(anyLong())).thenReturn(ListingCallResult.OK);
        when(listingClient.reinstate(anyLong())).thenReturn(ListingCallResult.OK);
        ownerId = TestUsers.insert(jdbc, "Sok Dara", "OWNER");
        TestUsers.addSubscription(jdbc, ownerId, "TRIAL", "TRIALING");
        endTrialAt(ownerId, clock.instant().plus(1, ChronoUnit.MINUTES));
        // The laptop has demo owners that are due too, the job must leave them alone here
        doAnswer(call -> isTestUser(call.getArgument(0)) ? call.callRealMethod() : BillingResult.SKIPPED)
                .when(invoiceService).billOwner(anyLong());
    }

    @AfterEach
    void tearDown() {
        TestUsers.deleteAll(jdbc);
    }

    ResultActions run(long userId, String role, String permission) throws Exception {
        return mockMvc.perform(post("/api/admin/auth/billing/run").header("X-User-Id", String.valueOf(userId))
                .header("X-User-Role", role).header("X-User-Permissions", permission));
    }

    ResultActions pay(long invoice, long card) throws Exception {
        return mockMvc.perform(post("/api/subscriptions/invoices/" + invoice + "/pay")
                .header("X-User-Id", String.valueOf(ownerId)).header("X-User-Role", "OWNER")
                .contentType(MediaType.APPLICATION_JSON).content("{\"paymentMethodId\":" + card + "}"));
    }

    long owner(String name) {
        long id = TestUsers.insert(jdbc, name, "OWNER");
        TestUsers.addSubscription(jdbc, id, "TRIAL", "TRIALING");
        endTrialAt(id, clock.instant().plus(1, ChronoUnit.MINUTES));
        return id;
    }

    void endTrialAt(long userId, Instant end) {
        jdbc.update("update subscriptions set started_at = ?, current_period_end = ? where user_id = ?",
                Timestamp.from(end.minus(14, ChronoUnit.DAYS)), Timestamp.from(end), userId);
    }

    long addCard(long userId, String last4) {
        jdbc.update("update payment_methods set is_default = false where user_id = ?", userId);
        return jdbc.queryForObject("insert into payment_methods (user_id, brand, last4, is_default) "
                + "values (?, 'VISA', ?, true) returning id", Long.class, userId, last4);
    }

    Map<String, Object> subscription(long userId) {
        return jdbc.queryForMap("select * from subscriptions where user_id = ?", userId);
    }

    static Instant endOf(Map<String, Object> subscription) {
        return ((Timestamp) subscription.get("current_period_end")).toInstant();
    }

    String statusOf(long userId) {
        return (String) subscription(userId).get("status");
    }

    Map<String, Object> invoice() {
        return jdbc.queryForMap("select i.* from invoices i join subscriptions s on s.id = i.subscription_id "
                + "where s.user_id = ? order by i.id desc limit 1", ownerId);
    }

    boolean isTestUser(long userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from users where id = ? "
                + "and email like '%@users.test')", Boolean.class, userId));
    }

    int emails(String type) {
        return jdbc.queryForObject("select count(*) from outbox where user_id = ? and type = ?", Integer.class,
                ownerId, type);
    }

    // The job and another call start at the same moment
    <T> T duringTheJob(Callable<T> other, List<BillingResult> job) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<BillingResult> run = pool.submit(() -> {
                start.await();
                return invoiceService.billOwner(ownerId);
            });
            Future<T> second = pool.submit(() -> {
                start.await();
                return other.call();
            });
            start.countDown();
            job.add(run.get());
            return second.get();
        } finally {
            pool.shutdownNow();
        }
    }

    int invoices() {
        return jdbc.queryForObject("select count(*) from invoices i join subscriptions s on s.id = i.subscription_id "
                + "where s.user_id = ?", Integer.class, ownerId);
    }

    List<Map<String, Object>> payments() {
        return jdbc.queryForList("select p.* from payments p join invoices i on i.id = p.invoice_id "
                + "join subscriptions s on s.id = i.subscription_id where s.user_id = ? order by p.id", ownerId);
    }
}
