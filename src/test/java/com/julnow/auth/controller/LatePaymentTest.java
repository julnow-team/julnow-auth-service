package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.julnow.auth.TestUsers;
import com.julnow.auth.model.subscription.BillingResult;

// Renewal, late payment and cancel of a paid plan. Every test starts with a PRO plan that ends in a minute
class LatePaymentTest extends BillingTestBase {

    private Instant end;

    @BeforeEach
    void paidPlan() {
        end = clock.instant().plus(1, ChronoUnit.MINUTES);
        jdbc.update("update subscriptions set plan_code = 'PRO', status = 'ACTIVE' where user_id = ?", ownerId);
    }

    @Test
    void renewsTheSamePlan() throws Exception {
        addCard(ownerId, GOOD);
        clock.plus(Duration.ofMinutes(2));
        // The job did not run yet, the owner still has the limit
        expectPlan("ACTIVE", 10);
        assertEquals(1, billingService.run().charged());

        Map<String, Object> row = subscription(ownerId);
        assertEquals("ACTIVE", row.get("status"));
        assertEquals("PRO", row.get("plan_code"));
        assertEquals(clock.instant().plus(30, ChronoUnit.DAYS), endOf(row));
        assertNull(row.get("grace_until"));
        assertEquals(new BigDecimal("29.00"), payments().getFirst().get("amount"));
        assertEquals(1, emails("PAYMENT_SUCCEEDED"));
        assertEquals(0, billingService.run().charged());
        assertEquals(1, payments().size());
    }

    // One charge on day 0, 1 and 2. The limit stays until day 3
    @Test
    void lateForThreeDaysThenPaused() throws Exception {
        addCard(ownerId, NO_FUNDS);
        clock.plus(Duration.ofMinutes(2));
        Instant graceUntil = clock.instant().plus(3, ChronoUnit.DAYS);
        for (int day = 0; day < 3; day++) {
            assertEquals(1, billingService.run().failed());
            // The second run of the day charges nothing
            clock.plus(Duration.ofHours(1));
            assertEquals(0, billingService.run().failed());
            assertEquals(day + 1, payments().size());
            assertEquals(day + 1, emails("PAYMENT_FAILED"));
            assertEquals(day + 1, invoice().get("attempt_count"));
            assertEquals(1, invoices());
            expectPlan("PAST_DUE", 10).andExpect(jsonPath("$.graceUntil").value(graceUntil.toString()))
                    .andExpect(jsonPath("$.endsAt").value(end.toString()));
            clock.plus(Duration.ofHours(23));
        }
        verify(listingClient, never()).pause(ownerId);

        // Day 3. The limit is gone before the job runs
        expectPlan("PAST_DUE", 0);
        assertEquals(1, billingService.run().expired());
        expectPlan("EXPIRED", 0).andExpect(jsonPath("$.graceUntil").isEmpty());
        assertEquals("FAILED", invoice().get("status"));
        assertEquals(3, payments().size());
        assertEquals(1, emails("PLAN_EXPIRED"));
        verify(listingClient).pause(ownerId);
        assertEquals(0, billingService.run().expired());
    }

    @Test
    void limitEndsExactlyWithTheGrace() throws Exception {
        addCard(ownerId, NO_FUNDS);
        clock.plus(Duration.ofMinutes(2));
        billingService.run();
        clock.plus(Duration.ofDays(3).minusMillis(1));
        expectPlan("PAST_DUE", 10);
        clock.plus(Duration.ofMillis(1));
        expectPlan("PAST_DUE", 0);
    }

    @Test
    void missedDayIsNotChargedLater() {
        addCard(ownerId, NO_FUNDS);
        clock.plus(Duration.ofMinutes(2));
        billingService.run();
        // Nothing runs on day 1
        clock.plus(Duration.ofDays(2));
        billingService.run();
        clock.plus(Duration.ofHours(1));
        billingService.run();
        assertEquals(2, payments().size());
        assertEquals(3, invoice().get("attempt_count"));
    }

    @Test
    void twoRunsOnALateDayChargeOnce() throws Exception {
        addCard(ownerId, NO_FUNDS);
        clock.plus(Duration.ofMinutes(2));
        billingService.run();
        clock.plus(Duration.ofDays(1));
        List<BillingResult> results = new ArrayList<>();
        results.add(duringTheJob(() -> invoiceService.billOwner(ownerId), results));
        assertTrue(results.contains(BillingResult.FAILED) && results.contains(BillingResult.SKIPPED));
        assertEquals(2, payments().size());
    }

    // The 30 days start on the first late day, the listings were online since then
    @Test
    void retryWithANewCardWorks() {
        addCard(ownerId, NO_FUNDS);
        clock.plus(Duration.ofMinutes(2));
        Instant firstDay = clock.instant();
        billingService.run();
        addCard(ownerId, GOOD);
        clock.plus(Duration.ofDays(1));
        assertEquals(1, billingService.run().charged());
        assertEquals("ACTIVE", statusOf(ownerId));
        assertEquals(firstDay.plus(30, ChronoUnit.DAYS), endOf(subscription(ownerId)));
        assertNull(subscription(ownerId).get("grace_until"));
        assertEquals("PAID", invoice().get("status"));
    }

    @Test
    void payDuringARetryChargesOnce() throws Exception {
        addCard(ownerId, NO_FUNDS);
        clock.plus(Duration.ofMinutes(2));
        billingService.run();
        long card = addCard(ownerId, GOOD);
        long invoice = invoiceService.checkout(ownerId, "PRO").id();
        clock.plus(Duration.ofDays(1));
        List<BillingResult> job = new ArrayList<>();
        int pay = duringTheJob(() -> pay(invoice, card).andReturn().getResponse().getStatus(), job);

        assertEquals(job.getFirst() == BillingResult.CHARGED ? 409 : 200, pay);
        assertEquals(1, payments().stream().filter(row -> "SUCCEEDED".equals(row.get("status"))).count());
        assertEquals("ACTIVE", statusOf(ownerId));
    }

    @Test
    void newPriceClosesTheOpenInvoice() throws Exception {
        long good = addCard(ownerId, GOOD);
        long onScreen = invoiceService.checkout(ownerId, "PRO").id();
        jdbc.update("update invoices set amount = 25 where id = ?", onScreen);
        addCard(ownerId, NO_FUNDS);
        clock.plus(Duration.ofMinutes(2));
        billingService.run();

        assertEquals("FAILED", jdbc.queryForObject("select status from invoices where id = ?", String.class, onScreen));
        assertEquals("PENDING", invoice().get("status"));
        assertEquals(new BigDecimal("29.00"), invoice().get("amount"));
        pay(onScreen, good).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVOICE_NOT_PAYABLE"));
        assertEquals(1, payments().size());
    }

    // The owner opened PRO on day 0. The same day is not charged twice, the next day STARTER is charged again
    @Test
    void anotherPlanOnTheScreenKeepsTheDays() throws Exception {
        jdbc.update("update subscriptions set plan_code = 'STARTER' where user_id = ?", ownerId);
        long good = addCard(ownerId, GOOD);
        addCard(ownerId, NO_FUNDS);
        clock.plus(Duration.ofMinutes(2));
        billingService.run();
        long onScreen = invoiceService.checkout(ownerId, "PRO").id();
        billingService.run();
        assertEquals(1, payments().size());

        clock.plus(Duration.ofDays(1));
        billingService.run();
        assertEquals(2, payments().size());
        assertEquals("STARTER", invoice().get("plan_code"));
        assertEquals(2, invoice().get("attempt_count"));
        pay(onScreen, good).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVOICE_NOT_PAYABLE"));
    }

    @Test
    void lateOwnerCannotTakeALowerPlan() throws Exception {
        clock.plus(Duration.ofMinutes(2));
        checkout("STARTER").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PLAN_TOO_LOW"));
        billingService.run();
        assertEquals("PAST_DUE", statusOf(ownerId));
        checkout("STARTER").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PLAN_TOO_LOW"));
        checkout("PRO").andExpect(status().isOk());

        clock.plus(Duration.ofDays(3));
        billingService.run();
        checkout("STARTER").andExpect(status().isOk());
    }

    @Test
    void renewalWithoutACardIsLateToo() {
        clock.plus(Duration.ofMinutes(2));
        assertEquals(1, billingService.run().failed());
        assertEquals(0, billingService.run().failed());
        assertEquals("PAST_DUE", statusOf(ownerId));
        assertEquals("PENDING", invoice().get("status"));
        assertEquals(0, payments().size());
        assertEquals(1, emails("PAYMENT_CARD_MISSING"));
        clock.plus(Duration.ofDays(1));
        billingService.run();
        assertEquals(2, emails("PAYMENT_CARD_MISSING"));
    }

    @Test
    void failedTapOfTheOwnerDoesNotCount() throws Exception {
        long card = addCard(ownerId, NO_FUNDS);
        clock.plus(Duration.ofMinutes(2));
        billingService.run();
        pay(((Number) invoice().get("id")).longValue(), card).andExpect(status().isPaymentRequired());
        assertEquals(1, invoice().get("attempt_count"));
        assertEquals("PAST_DUE", statusOf(ownerId));
        clock.plus(Duration.ofDays(1));
        billingService.run();
        assertEquals(3, payments().size());
    }

    // A new invoice after the end, and 30 days from the payment
    @Test
    void paysAfterTheEnd() throws Exception {
        addCard(ownerId, NO_FUNDS);
        clock.plus(Duration.ofMinutes(2));
        billingService.run();
        long old = ((Number) invoice().get("id")).longValue();
        clock.plus(Duration.ofDays(3));
        billingService.run();

        long card = addCard(ownerId, GOOD);
        pay(old, card).andExpect(status().isConflict());
        long invoice = invoiceService.checkout(ownerId, "STARTER").id();
        pay(invoice, card).andExpect(status().isOk());
        assertEquals("ACTIVE", statusOf(ownerId));
        assertEquals(clock.instant().plus(30, ChronoUnit.DAYS), endOf(subscription(ownerId)));
        verify(listingClient, timeout(3000)).reinstate(ownerId);
    }

    @Test
    void suspendedOwnerIsNotCharged() {
        addCard(ownerId, NO_FUNDS);
        clock.plus(Duration.ofMinutes(2));
        billingService.run();
        jdbc.update("update users set status = 'SUSPENDED' where id = ?", ownerId);
        clock.plus(Duration.ofDays(1));
        billingService.run();
        assertEquals(1, payments().size());
        clock.plus(Duration.ofDays(2));
        billingService.run();
        assertEquals("EXPIRED", statusOf(ownerId));
        assertEquals(0, emails("PLAN_EXPIRED"));
    }

    @Test
    void cancelledPlanEndsWithoutACharge() throws Exception {
        addCard(ownerId, GOOD);
        cancel("cancel", ownerId).andExpect(status().isOk())
                .andExpect(jsonPath("$.cancelAtPeriodEnd").value(true))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.listingLimit").value(10));
        billingService.run();
        assertEquals("ACTIVE", statusOf(ownerId));

        clock.plus(Duration.ofMinutes(2));
        expectPlan("ACTIVE", 0);
        assertEquals(1, billingService.run().expired());
        expectPlan("EXPIRED", 0).andExpect(jsonPath("$.cancelAtPeriodEnd").value(false));
        assertEquals(0, payments().size());
        verify(listingClient).pause(ownerId);
    }

    @Test
    void cancelAndResumeTwiceChangeNothingMore() throws Exception {
        addCard(ownerId, GOOD);
        for (String action : List.of("cancel", "cancel", "resume", "resume")) {
            cancel(action, ownerId).andExpect(status().isOk())
                    .andExpect(jsonPath("$.cancelAtPeriodEnd").value("cancel".equals(action)));
        }
        clock.plus(Duration.ofMinutes(2));
        assertEquals(1, billingService.run().charged());
    }

    @Test
    void cancelledTrialIsNotCharged() throws Exception {
        jdbc.update("update subscriptions set plan_code = 'TRIAL', status = 'TRIALING' where user_id = ?", ownerId);
        addCard(ownerId, GOOD);
        cancel("cancel", ownerId).andExpect(status().isOk());
        clock.plus(Duration.ofMinutes(2));
        billingService.run();
        assertEquals("EXPIRED", statusOf(ownerId));
        assertEquals(0, payments().size());
    }

    @Test
    void onlyARunningPlanCanBeCancelled() throws Exception {
        clock.plus(Duration.ofMinutes(2));
        for (int i = 0; i < 2; i++) {
            for (String action : List.of("cancel", "resume")) {
                cancel(action, ownerId).andExpect(status().isConflict())
                        .andExpect(jsonPath("$.code").value("SUBSCRIPTION_NOT_RUNNING"));
            }
            billingService.run();
        }
        assertEquals("PAST_DUE", statusOf(ownerId));
    }

    // The header says OWNER, the database decides
    @Test
    void onlyOwnersCancel() throws Exception {
        long tenant = TestUsers.insert(jdbc, "Keo Bopha", "TENANT");
        for (String action : List.of("cancel", "resume")) {
            cancel(action, tenant).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
            mockMvc.perform(post("/api/subscriptions/" + action)).andExpect(status().isUnauthorized());
        }
        jdbc.update("update users set status = 'SUSPENDED' where id = ?", ownerId);
        cancel("cancel", ownerId).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
        assertEquals(false, subscription(ownerId).get("cancel_at_period_end"));
    }

    private ResultActions cancel(String action, long userId) throws Exception {
        return mockMvc.perform(post("/api/subscriptions/" + action).header("X-User-Id", String.valueOf(userId))
                .header("X-User-Role", "OWNER"));
    }

    private ResultActions checkout(String plan) throws Exception {
        return mockMvc.perform(post("/api/subscriptions/checkout").header("X-User-Id", String.valueOf(ownerId))
                .header("X-User-Role", "OWNER").contentType(MediaType.APPLICATION_JSON)
                .content("{\"planCode\":\"" + plan + "\"}"));
    }

    private ResultActions expectPlan(String status, int limit) throws Exception {
        return mockMvc.perform(get("/api/subscriptions/me").header("X-User-Id", String.valueOf(ownerId))
                        .header("X-User-Role", "OWNER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.listingLimit").value(limit));
    }
}
