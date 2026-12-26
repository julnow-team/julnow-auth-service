package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.julnow.auth.TestUsers;
import com.julnow.auth.client.ListingCallResult;
import com.julnow.auth.model.subscription.BillingResult;

// The end of a trial
class BillingJobTest extends BillingTestBase {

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
        assertEquals(BillingResult.SKIPPED, invoiceService.billOwner(ownerId));
        clock.plus(Duration.ofMillis(1));
        assertEquals(BillingResult.EXPIRED, invoiceService.billOwner(ownerId));
        assertEquals(BillingResult.SKIPPED, invoiceService.billOwner(ownerId));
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
        List<BillingResult> results = new ArrayList<>();
        results.add(duringTheJob(() -> invoiceService.billOwner(ownerId), results));
        assertTrue(results.contains(BillingResult.CHARGED) && results.contains(BillingResult.SKIPPED));
        assertEquals(1, payments().size());
    }

    // The owner presses Pay while the job runs. Who comes second sees the closed or paid invoice
    @Test
    void payDuringTheJobChargesOnce() throws Exception {
        long card = addCard(ownerId, GOOD);
        long invoice = invoiceService.checkout(ownerId, "PRO").id();
        clock.plus(Duration.ofMinutes(2));
        List<BillingResult> job = new ArrayList<>();
        int pay = duringTheJob(() -> pay(invoice, card).andReturn().getResponse().getStatus(), job);

        boolean jobCharged = job.getFirst() == BillingResult.CHARGED;
        assertEquals(jobCharged ? 409 : 200, pay);
        assertEquals(jobCharged ? "STARTER" : "PRO", subscription(ownerId).get("plan_code"));
        assertEquals("ACTIVE", statusOf(ownerId));
        assertEquals(1, payments().size());
    }

    // The same late rules as a paid plan. The plan stays TRIAL until it is paid
    @Test
    void failedTrialChargeIsLateForThreeDays() throws Exception {
        addCard(ownerId, DECLINED);
        clock.plus(Duration.ofMinutes(2));
        Instant firstDay = clock.instant();
        billingService.run();

        assertEquals("PAST_DUE", statusOf(ownerId));
        assertEquals("TRIAL", subscription(ownerId).get("plan_code"));
        assertEquals("STARTER", invoice().get("plan_code"));
        assertEquals("CARD_DECLINED", payments().getFirst().get("failure_code"));
        verify(listingClient, never()).pause(ownerId);

        clock.plus(Duration.ofHours(5));
        long card = addCard(ownerId, GOOD);
        pay(((Number) invoice().get("id")).longValue(), card).andExpect(status().isOk());
        assertEquals("STARTER", subscription(ownerId).get("plan_code"));
        assertEquals(firstDay.plus(30, ChronoUnit.DAYS), endOf(subscription(ownerId)));
    }

    // Left from before the late rules: charged once, but still TRIALING
    @Test
    void oldFailedTrialGetsTheLateRules() {
        addCard(ownerId, DECLINED);
        long invoice = invoiceService.checkout(ownerId, "STARTER").id();
        jdbc.update("update invoices set attempt_count = 1 where id = ?", invoice);
        clock.plus(Duration.ofMinutes(2));
        assertEquals(BillingResult.FAILED, invoiceService.billOwner(ownerId));
        assertEquals("PAST_DUE", statusOf(ownerId));
        assertEquals(1, invoice().get("attempt_count"));
    }

    @Test
    void openProInvoiceIsChargedAsStarter() {
        addCard(ownerId, GOOD);
        invoiceService.checkout(ownerId, "PRO");
        clock.plus(Duration.ofMinutes(2));
        billingService.run();
        assertEquals("STARTER", subscription(ownerId).get("plan_code"));
        // The PRO invoice is closed, the payment is on a new one
        assertEquals(2, invoices());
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
        doThrow(new IllegalStateException("broken")).when(invoiceService).billOwner(ownerId);
        clock.plus(Duration.ofMinutes(2));
        billingService.run();
        assertEquals("TRIALING", statusOf(ownerId));
        assertEquals("EXPIRED", statusOf(next));
    }

    // Three calls without an answer are enough, one that failed for its owner is not counted
    @Test
    void stopsCallingWhenListingServiceIsDown() {
        List<Long> owners = List.of(owner("A One"), owner("B Two"), owner("C Three"), owner("D Four"));
        jdbc.update("update subscriptions set status = 'ACTIVE', current_period_end = ? where user_id in (?, ?, ?, ?)",
                Timestamp.from(clock.instant().plus(9, ChronoUnit.DAYS)), owners.get(0), owners.get(1), owners.get(2),
                owners.get(3));
        when(listingClient.reinstate(anyLong())).thenReturn(ListingCallResult.NO_ANSWER);
        assertEquals(3, billingService.run().listingCallsFailed());
        verify(listingClient, times(3)).reinstate(anyLong());
        verify(listingClient, never()).pause(anyLong());

        when(listingClient.reinstate(anyLong())).thenReturn(ListingCallResult.FAILED);
        billingService.run();
        verify(listingClient).reinstate(owners.get(3));
    }

    // listing-service was down, the next run sends the pause again
    @Test
    void failedPauseIsSentAgain() {
        when(listingClient.pause(ownerId)).thenReturn(ListingCallResult.FAILED);
        clock.plus(Duration.ofMinutes(2));
        assertEquals(1, billingService.run().listingCallsFailed());
        assertEquals("EXPIRED", statusOf(ownerId));

        when(listingClient.pause(ownerId)).thenReturn(ListingCallResult.OK);
        assertEquals(0, billingService.run().listingCallsFailed());
    }

    @Test
    void payAfterTheEndReinstatesAndAFailedPayDoesNot() throws Exception {
        clock.plus(Duration.ofMinutes(2));
        invoiceService.billOwner(ownerId);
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
}
