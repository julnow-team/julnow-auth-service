package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import com.julnow.auth.client.ListingClient;
import com.julnow.auth.model.subscription.TrialEndResult;
import com.julnow.auth.service.service.BillingService;
import com.julnow.auth.service.service.InvoiceService;
import com.julnow.auth.service.service.OtpSender;

// The end of a trial against the local Postgres, nothing is rolled back by the test.
// The laptop has real demo owners. The whole job only runs with the clock a few minutes later, so their trials
// are not touched. The 14 days are tested with endTrial for one owner
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BillingJobTest {

    private static final String GOOD = "4242";
    private static final String DECLINED = "0002";

    @TestConfiguration
    static class ClockTestConfig {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BillingService billingService;

    @MockitoSpyBean
    private InvoiceService invoiceService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MutableClock clock;

    @MockitoBean
    private ListingClient listingClient;

    @MockitoBean
    private OtpSender otpSender;

    private long ownerId;

    @BeforeEach
    void setUp() {
        TestUsers.deleteAll(jdbc);
        clock.reset();
        when(listingClient.pause(anyLong())).thenReturn(true);
        when(listingClient.reinstate(anyLong())).thenReturn(true);
        ownerId = TestUsers.insert(jdbc, "Sok Dara", "OWNER");
        TestUsers.addSubscription(jdbc, ownerId, "TRIAL", "TRIALING");
        endTrialAt(ownerId, clock.instant().plus(1, ChronoUnit.MINUTES));
    }

    @AfterEach
    void tearDown() {
        TestUsers.deleteAll(jdbc);
    }

    @Test
    void runningTrialIsNotTouched() {
        addCard(ownerId, GOOD);
        billingService.run();
        assertEquals("TRIALING", statusOf(ownerId));
        assertEquals(0, payments().size());
    }

    @Test
    void trialWithACardBecomesStarter() {
        addCard(ownerId, GOOD);
        clock.plus(Duration.ofMinutes(2));
        billingService.run();

        Map<String, Object> row = subscription(ownerId);
        assertEquals("ACTIVE", row.get("status"));
        assertEquals("STARTER", row.get("plan_code"));
        assertEquals(clock.instant().plus(30, ChronoUnit.DAYS), endOf(row));
        assertEquals(1, payments().size());
        assertEquals(new BigDecimal("15.00"), payments().getFirst().get("amount"));
        assertEquals("PAID", invoice().get("status"));
        assertEquals(1, invoice().get("attempt_count"));
        verify(listingClient, never()).pause(ownerId);
        verify(listingClient, timeout(3000).atLeastOnce()).reinstate(ownerId);
    }

    @Test
    void trialWithoutACardExpiresAndPauses() {
        clock.plus(Duration.ofMinutes(2));
        billingService.run();
        assertEquals("EXPIRED", statusOf(ownerId));
        assertEquals(0, invoices());
        verify(listingClient).pause(ownerId);
        verify(listingClient, never()).reinstate(ownerId);
    }

    @Test
    void fourteenDaysLater() {
        endTrialAt(ownerId, clock.instant().plus(14, ChronoUnit.DAYS));
        clock.plus(Duration.ofDays(14).minusMillis(1));
        assertEquals(TrialEndResult.SKIPPED, invoiceService.endTrial(ownerId));
        clock.plus(Duration.ofMillis(1));
        assertEquals(TrialEndResult.EXPIRED, invoiceService.endTrial(ownerId));
        assertEquals(TrialEndResult.SKIPPED, invoiceService.endTrial(ownerId));
    }

    @Test
    void secondRunChangesNothing() {
        addCard(ownerId, GOOD);
        long noCard = owner("Chan Vuthy");
        clock.plus(Duration.ofMinutes(2));
        billingService.run();
        Map<String, Object> paid = subscription(ownerId);
        Map<String, Object> expired = subscription(noCard);

        clock.plus(Duration.ofMinutes(1));
        billingService.run();
        assertEquals(paid, subscription(ownerId));
        assertEquals(expired, subscription(noCard));
        assertEquals(1, payments().size());
    }

    @Test
    void twoRunsAtTheSameTimeChargeOnce() throws Exception {
        addCard(ownerId, GOOD);
        clock.plus(Duration.ofMinutes(2));
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<TrialEndResult>> runs = List.of(pool.submit(() -> endTrialAfter(start)),
                    pool.submit(() -> endTrialAfter(start)));
            start.countDown();
            List<TrialEndResult> results = List.of(runs.get(0).get(), runs.get(1).get());
            assertTrue(results.contains(TrialEndResult.CHARGED) && results.contains(TrialEndResult.SKIPPED));
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, payments().size());
    }

    // The owner presses Pay while the job runs. Who comes second sees the paid invoice
    @Test
    void payDuringTheJobChargesOnce() throws Exception {
        long card = addCard(ownerId, GOOD);
        long invoice = invoiceService.checkout(ownerId, "PRO").id();
        clock.plus(Duration.ofMinutes(2));
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<TrialEndResult> job = pool.submit(() -> endTrialAfter(start));
            Future<Integer> pay = pool.submit(() -> {
                start.await();
                return pay(invoice, card).andReturn().getResponse().getStatus();
            });
            start.countDown();
            boolean jobCharged = job.get() == TrialEndResult.CHARGED;
            assertEquals(jobCharged ? 409 : 200, pay.get());
            assertEquals(jobCharged ? "STARTER" : "PRO", subscription(ownerId).get("plan_code"));
        } finally {
            pool.shutdownNow();
        }
        assertEquals("ACTIVE", statusOf(ownerId));
        assertEquals(1, payments().size());
    }

    // The late rules come with S2, here the card is only not charged again
    @Test
    void failedChargeIsTriedOnce() throws Exception {
        addCard(ownerId, DECLINED);
        Map<String, Object> before = subscription(ownerId);
        clock.plus(Duration.ofMinutes(2));
        billingService.run();
        clock.plus(Duration.ofMinutes(1));
        billingService.run();

        assertEquals(before, subscription(ownerId));
        assertEquals(1, payments().size());
        assertEquals("CARD_DECLINED", payments().getFirst().get("failure_code"));
        assertEquals("PENDING", invoice().get("status"));
        verify(listingClient, never()).pause(ownerId);

        // The owner can still pay it with another card
        long card = addCard(ownerId, GOOD);
        pay(((Number) invoice().get("id")).longValue(), card).andExpect(status().isOk());
        assertEquals("ACTIVE", statusOf(ownerId));
    }

    @Test
    void openProInvoiceIsChargedAsStarter() throws Exception {
        addCard(ownerId, GOOD);
        invoiceService.checkout(ownerId, "PRO");
        clock.plus(Duration.ofMinutes(2));
        billingService.run();
        assertEquals("STARTER", subscription(ownerId).get("plan_code"));
        assertEquals(1, invoices());
        assertEquals(new BigDecimal("15.00"), payments().getFirst().get("amount"));
    }

    @Test
    void suspendedOwnerIsNeverCharged() {
        addCard(ownerId, GOOD);
        jdbc.update("update users set status = 'SUSPENDED' where id = ?", ownerId);
        clock.plus(Duration.ofMinutes(2));
        billingService.run();
        assertEquals("EXPIRED", statusOf(ownerId));
        assertEquals(0, payments().size());
    }

    @Test
    void oneBrokenOwnerDoesNotStopTheOthers() {
        long next = owner("Chan Vuthy");
        doThrow(new IllegalStateException("broken")).when(invoiceService).endTrial(eq(ownerId));
        clock.plus(Duration.ofMinutes(2));
        billingService.run();
        assertEquals("TRIALING", statusOf(ownerId));
        assertEquals("EXPIRED", statusOf(next));
    }

    // listing-service was down, the next run sends the pause again
    @Test
    void failedPauseIsSentAgain() {
        when(listingClient.pause(ownerId)).thenReturn(false);
        clock.plus(Duration.ofMinutes(2));
        assertEquals(1, billingService.run().listingCallsFailed());
        assertEquals("EXPIRED", statusOf(ownerId));

        when(listingClient.pause(ownerId)).thenReturn(true);
        assertEquals(0, billingService.run().listingCallsFailed());
    }

    @Test
    void payAfterTheEndReinstatesAndAFailedPayDoesNot() throws Exception {
        clock.plus(Duration.ofMinutes(2));
        invoiceService.endTrial(ownerId);
        long invoice = invoiceService.checkout(ownerId, "PRO").id();

        pay(invoice, addCard(ownerId, DECLINED)).andExpect(status().isPaymentRequired());
        verify(listingClient, after(300).never()).reinstate(ownerId);

        pay(invoice, addCard(ownerId, GOOD)).andExpect(status().isOk());
        verify(listingClient, timeout(3000)).reinstate(ownerId);
        assertEquals("ACTIVE", statusOf(ownerId));
    }

    @Test
    void runNeedsPaymentsManage() throws Exception {
        long finance = TestUsers.insertAdmin(jdbc, "s1finance", "FINANCE");
        long support = TestUsers.insertAdmin(jdbc, "s1support", "SUPPORT");
        clock.plus(Duration.ofMinutes(2));

        run(finance, "ADMIN", "PAYMENTS_VIEW").andExpect(status().isForbidden());
        run(ownerId, "OWNER", "PAYMENTS_MANAGE").andExpect(status().isForbidden());
        // The token still has the permission, the database does not
        run(support, "ADMIN", "PAYMENTS_MANAGE").andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/auth/billing/run")).andExpect(status().isUnauthorized());
        assertEquals("TRIALING", statusOf(ownerId));

        run(finance, "ADMIN", "PAYMENTS_MANAGE").andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$.charged").value(0))
                .andExpect(jsonPath("$.failed").value(0))
                .andExpect(jsonPath("$.listingCallsFailed").value(0));
        assertEquals("EXPIRED", statusOf(ownerId));

        jdbc.update("update users set status = 'SUSPENDED' where id = ?", finance);
        run(finance, "ADMIN", "PAYMENTS_MANAGE").andExpect(status().isUnauthorized());
    }

    private TrialEndResult endTrialAfter(CountDownLatch start) throws Exception {
        start.await();
        return invoiceService.endTrial(ownerId);
    }

    private ResultActions run(long userId, String role, String permission) throws Exception {
        return mockMvc.perform(post("/api/admin/auth/billing/run").header("X-User-Id", String.valueOf(userId))
                .header("X-User-Role", role).header("X-User-Permissions", permission));
    }

    private ResultActions pay(long invoice, long card) throws Exception {
        return mockMvc.perform(post("/api/subscriptions/invoices/" + invoice + "/pay")
                .header("X-User-Id", String.valueOf(ownerId)).header("X-User-Role", "OWNER")
                .contentType(MediaType.APPLICATION_JSON).content("{\"paymentMethodId\":" + card + "}"));
    }

    private long owner(String name) {
        long id = TestUsers.insert(jdbc, name, "OWNER");
        TestUsers.addSubscription(jdbc, id, "TRIAL", "TRIALING");
        endTrialAt(id, clock.instant().plus(1, ChronoUnit.MINUTES));
        return id;
    }

    private void endTrialAt(long userId, Instant end) {
        jdbc.update("update subscriptions set started_at = ?, current_period_end = ? where user_id = ?",
                Timestamp.from(end.minus(14, ChronoUnit.DAYS)), Timestamp.from(end), userId);
    }

    private long addCard(long userId, String last4) {
        jdbc.update("update payment_methods set is_default = false where user_id = ?", userId);
        return jdbc.queryForObject("insert into payment_methods (user_id, brand, last4, is_default) "
                + "values (?, 'VISA', ?, true) returning id", Long.class, userId, last4);
    }

    private Map<String, Object> subscription(long userId) {
        return jdbc.queryForMap("select * from subscriptions where user_id = ?", userId);
    }

    private static Instant endOf(Map<String, Object> subscription) {
        return ((Timestamp) subscription.get("current_period_end")).toInstant();
    }

    private String statusOf(long userId) {
        return (String) subscription(userId).get("status");
    }

    private Map<String, Object> invoice() {
        return jdbc.queryForMap("select i.* from invoices i join subscriptions s on s.id = i.subscription_id "
                + "where s.user_id = ?", ownerId);
    }

    private int invoices() {
        return jdbc.queryForObject("select count(*) from invoices i join subscriptions s on s.id = i.subscription_id "
                + "where s.user_id = ?", Integer.class, ownerId);
    }

    private List<Map<String, Object>> payments() {
        return jdbc.queryForList("select p.* from payments p join invoices i on i.id = p.invoice_id "
                + "join subscriptions s on s.id = i.subscription_id where s.user_id = ? order by p.id", ownerId);
    }
}
