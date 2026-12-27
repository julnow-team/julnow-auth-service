package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.julnow.auth.TestUsers;

import tools.jackson.databind.JsonNode;

// GET /api/admin/auth/subscriptions and /plans
class AdminSubscriptionTest extends AdminBillingViewTestBase {

    // PRO, late, two charges done
    private long lateOwner;
    private long late;
    private long openInvoice;

    // TRIAL, running, no card and no invoice
    private long trial;

    @BeforeEach
    void addOwners() {
        trial = subscription(owner("S3a Trial"), "TRIAL", "TRIALING", days(5), null);
        lateOwner = owner("S3a Late");
        late = subscription(lateOwner, "PRO", "PAST_DUE", days(-1), days(2));
        jdbc.update("update subscriptions set started_at = ? where id = ?", time(days(-30)), late);
        openInvoice = invoice(late, "PENDING", "29", 2, days(-1));
        card(lateOwner, "4242", false);
        card(lateOwner, "0002", true);
    }

    @Test
    void listShapeMatchesTheContract() throws Exception {
        JsonNode page = json(SUBSCRIPTIONS + "?q=s3a");
        assertEquals(Set.of("items", "page", "size", "totalItems", "totalPages"), fieldNames(page));
        assertEquals(2, page.get("totalItems").asInt());

        // Newest first
        JsonNode item = page.get("items").get(0);
        assertEquals(Set.of("id", "owner", "planCode", "status", "billing", "price", "startedAt", "endsAt",
                "graceUntil", "cancelAtPeriodEnd", "defaultCard"), fieldNames(item));
        assertEquals(late, item.get("id").asLong());
        assertEquals(Set.of("id", "fullName", "email", "status"), fieldNames(item.get("owner")));
        assertEquals(lateOwner, item.get("owner").get("id").asLong());
        assertEquals("PAST_DUE", item.get("billing").asString());
        assertEquals(0, new BigDecimal("29").compareTo(item.get("price").decimalValue()));
        assertEquals("{\"brand\":\"VISA\",\"last4\":\"0002\"}", item.get("defaultCard").toString());

        JsonNode second = page.get("items").get(1);
        assertEquals(trial, second.get("id").asLong());
        assertTrue(second.get("billing").isNull());
        assertTrue(second.get("graceUntil").isNull());
        assertTrue(second.get("defaultCard").isNull());
    }

    @Test
    void datesAreTheSavedOnes() throws Exception {
        jdbc.update("update users set created_at = '2025-03-04T05:06:07Z' where id = ?", lateOwner);
        JsonNode item = json(SUBSCRIPTIONS + "?q=s3a.late@users").get("items").get(0);
        JsonNode detail = json(SUBSCRIPTIONS + "/" + late);
        for (JsonNode node : List.of(item, detail)) {
            assertEquals(days(-30), instant(node, "startedAt"));
            assertEquals(days(-1), instant(node, "endsAt"));
            assertEquals(days(2), instant(node, "graceUntil"));
        }
        assertEquals(Instant.parse("2025-03-04T05:06:07Z"), instant(detail.get("owner"), "memberSince"));
    }

    @Test
    void cancelledPlanIsMarked() throws Exception {
        jdbc.update("update subscriptions set cancel_at_period_end = true where id = ?", trial);
        assertTrue(json(SUBSCRIPTIONS + "?q=s3a.trial@users").get("items").get(0).get("cancelAtPeriodEnd")
                .asBoolean());
        assertTrue(json(SUBSCRIPTIONS + "/" + trial).get("cancelAtPeriodEnd").asBoolean());
        assertFalse(json(SUBSCRIPTIONS + "/" + late).get("cancelAtPeriodEnd").asBoolean());
    }

    @Test
    void backslashIsANormalCharacter() throws Exception {
        long backslash = subscription(owner("S3a Back\\Slash"), "PRO", "ACTIVE", days(5), null);
        long billed = invoice(backslash, "PAID", "29", 0, days(-1));
        for (String q : List.of("back\\slash", "s3a back\\")) {
            assertEquals(List.of(backslash), ids("q=" + q));
            assertEquals(List.of(billed), idsOf(json(INVOICES + "?q=" + q)));
        }
        // One backslash does not escape the next letter
        assertEquals(List.of(), ids("q=s3a\\ late"));
        assertEquals(List.of(), idsOf(json(INVOICES + "?q=s3a\\ late")));
    }

    @Test
    void filters() throws Exception {
        assertEquals(List.of(late, trial), ids("q=s3a"));
        assertEquals(List.of(late), ids("q=s3a.late@users"));
        assertEquals(List.of(late), ids("q=S3A LATE"));
        assertEquals(List.of(trial), ids("q=s3a&health=HEALTHY"));
        assertEquals(List.of(late), ids("q=s3a&health=NEEDS_ACTION"));
        assertEquals(List.of(trial), ids("q=s3a&status=TRIALING"));
        assertEquals(List.of(), ids("q=s3a&status=EXPIRED"));
        assertEquals(List.of(late), ids("q=s3a&plan=PRO"));
        assertEquals(List.of(late), ids("q=s3a&billing=PAST_DUE"));
        assertEquals(List.of(), ids("q=s3a&billing=PAID"));
        assertEquals(List.of(late), ids("q=s3a&health=NEEDS_ACTION&status=PAST_DUE&plan=PRO&billing=PAST_DUE"));
        assertEquals(List.of(late, trial), ids("q=s3a&health=&status=&plan=&billing="));
    }

    @Test
    void percentAndUnderscoreAreNormalCharacters() throws Exception {
        long percent = subscription(owner("S3a 50% Off"), "PRO", "ACTIVE", days(5), null);
        assertEquals(List.of(percent), idsOf(json(SUBSCRIPTIONS + "?q=s3a 50%")));
        // "_" would match any character
        assertEquals(List.of(), ids("q=s3a_late"));
        assertEquals(List.of(), ids("q=s3a%late"));
    }

    @Test
    void paging() throws Exception {
        JsonNode second = json(SUBSCRIPTIONS + "?q=s3a&size=1&page=1");
        assertEquals(List.of(trial), idsOf(second));
        assertEquals(2, second.get("totalPages").asInt());
        assertEquals(List.of(), ids("q=s3a&size=50&page=" + Integer.MAX_VALUE));
    }

    @Test
    void wrongParametersAre400() throws Exception {
        for (String query : List.of("health=BAD", "status=CANCELLED", "status=BAD", "plan=NONE", "plan=GOLD",
                "billing=REFUNDED", "page=-1", "page=abc", "size=0", "size=51", "q=" + "a".repeat(101))) {
            expectError(admin(SUBSCRIPTIONS + "?" + query), 400, "VALIDATION_FAILED");
        }
    }

    @Test
    void everyEndpointChecksTheAdmin() throws Exception {
        List<String> urls = List.of(SUBSCRIPTIONS, SUBSCRIPTIONS + "/stats", SUBSCRIPTIONS + "/" + late, INVOICES,
                INVOICES + "/stats", INVOICES + "/" + openInvoice, PLANS);
        long support = TestUsers.insertAdmin(jdbc, "s3a.support", "SUPPORT");
        long suspended = TestUsers.insertAdmin(jdbc, "s3a.suspended", "FINANCE");
        jdbc.update("update users set status = 'SUSPENDED' where id = ?", suspended);
        for (String url : urls) {
            body(url);
            expectError(get(url), 401, "UNAUTHORIZED");
            expectError(as(get(url), lateOwner, "OWNER", "PAYMENTS_VIEW"), 403, "FORBIDDEN");
            expectError(as(get(url), adminId, "ADMIN", "USERS_VIEW"), 403, "FORBIDDEN");
            // The token still has the permission, the database does not
            expectError(as(get(url), support, "ADMIN", "PAYMENTS_VIEW"), 403, "FORBIDDEN");
            expectError(as(get(url), suspended, "ADMIN", "PAYMENTS_VIEW"), 401, "UNAUTHORIZED");
            expectError(as(get(url), lateOwner, "ADMIN", "PAYMENTS_VIEW"), 401, "UNAUTHORIZED");
        }
    }

    @Test
    void deletedOwnerIsLeftOut() throws Exception {
        invoice(late, "PAID", "29", 0, days(-2));
        JsonNode before = json(SUBSCRIPTIONS + "/stats");
        JsonNode invoicesBefore = json(INVOICES + "/stats");
        long subscribers = subscribers("PRO");
        jdbc.update("update users set status = 'DELETED' where id = ?", lateOwner);

        assertEquals(List.of(trial), ids("q=s3a"));
        expectError(admin(SUBSCRIPTIONS + "/" + late), 404, "SUBSCRIPTION_NOT_FOUND");
        expectError(admin(INVOICES + "/" + openInvoice), 404, "INVOICE_NOT_FOUND");
        assertEquals(0, json(INVOICES + "?q=s3a").get("totalItems").asInt());
        JsonNode after = json(SUBSCRIPTIONS + "/stats");
        assertEquals(before.get("all").asLong() - 1, after.get("all").asLong());
        assertEquals(before.get("late").get("count").asLong() - 1, after.get("late").get("count").asLong());
        assertEquals(subscribers - 1, subscribers("PRO"));
        assertEquals(new BigDecimal("-29.00"), money(after.get("late"), "amountAtRisk")
                .subtract(money(before.get("late"), "amountAtRisk")).setScale(2));
        assertEquals(new BigDecimal("-29.00"), money(after, "collectedLast30Days")
                .subtract(money(before, "collectedLast30Days")).setScale(2));
        JsonNode invoicesAfter = json(INVOICES + "/stats");
        assertEquals(new BigDecimal("-29.00"), money(invoicesAfter, "collected")
                .subtract(money(invoicesBefore, "collected")).setScale(2));
        assertEquals(-1, delta(invoicesBefore, invoicesAfter, "paidCount"));
        assertEquals(-1, delta(invoicesBefore, invoicesAfter, "pendingCount"));
    }

    @Test
    void stats() throws Exception {
        JsonNode before = json(SUBSCRIPTIONS + "/stats");

        long active = subscription(owner("S3a Renews"), "PRO", "ACTIVE", days(6), null);
        invoice(active, "PAID", "29.00", 0, days(-29));
        invoice(active, "PAID", "15.00", 0, days(-31));
        long cancelled = subscription(owner("S3a Cancelled"), "PRO", "ACTIVE", days(6), null);
        jdbc.update("update subscriptions set cancel_at_period_end = true where id = ?", cancelled);
        subscription(owner("S3a Later"), "PRO", "ACTIVE", days(8), null);
        subscription(owner("S3a Gone"), "PRO", "EXPIRED", days(-8), null);
        long secondLate = subscription(owner("S3a Late Two"), "STARTER", "PAST_DUE", days(-1), days(2));
        invoice(secondLate, "PENDING", "15.50", 1, days(-1));
        JsonNode after = json(SUBSCRIPTIONS + "/stats");

        assertEquals(Set.of("asOf", "all", "healthy", "needsAction", "active", "onTrial", "late",
                "renewalsNext7Days", "collectedLast30Days"), fieldNames(after));
        assertEquals(5, delta(before, after, "all"));
        assertEquals(3, delta(before, after, "healthy"));
        assertEquals(2, delta(before, after, "needsAction"));
        assertEquals(3, delta(before, after, "active"));
        assertEquals(0, delta(before, after, "onTrial"));
        assertEquals(1, delta(before, after, "renewalsNext7Days"));
        assertEquals(1, delta(before.get("late"), after.get("late"), "count"));
        assertEquals(new BigDecimal("15.50"), money(after.get("late"), "amountAtRisk")
                .subtract(money(before.get("late"), "amountAtRisk")).setScale(2));
        assertEquals(new BigDecimal("29.00"), money(after, "collectedLast30Days")
                .subtract(money(before, "collectedLast30Days")).setScale(2));
    }

    @Test
    void detailOfALatePlan() throws Exception {
        jdbc.update("update users set phone = '+85599000111' where id = ?", lateOwner);
        payment(openInvoice, "CARD_DECLINED", "0002", days(-1));
        long last = payment(openInvoice, "INSUFFICIENT_FUNDS", "9995", now);

        JsonNode detail = json(SUBSCRIPTIONS + "/" + late);
        assertEquals(Set.of("id", "owner", "planCode", "status", "billing", "price", "startedAt", "endsAt",
                "graceUntil", "cancelAtPeriodEnd", "defaultCard", "nextPlanCode", "late", "openInvoice",
                "lastPaymentId", "allowedActions", "events"), fieldNames(detail));
        assertEquals(Set.of("id", "fullName", "email", "status", "phone", "memberSince", "trust"),
                fieldNames(detail.get("owner")));
        assertEquals("+85599000111", detail.get("owner").get("phone").asString());
        assertEquals("VERIFIED", detail.get("owner").get("trust").asString());
        assertTrue(detail.get("nextPlanCode").isNull());
        assertEquals("{\"daysCharged\":2,\"lastFailureCode\":\"INSUFFICIENT_FUNDS\",\"extendedDays\":0}",
                detail.get("late").toString());
        assertEquals(openInvoice, detail.get("openInvoice").get("id").asLong());
        assertEquals(Set.of("id", "planCode", "amount", "status", "periodStart", "periodEnd", "createdAt", "paidAt"),
                fieldNames(detail.get("openInvoice")));
        assertEquals(last, detail.get("lastPaymentId").asLong());
        assertEquals(List.of("RETRY_PAYMENT", "EXTEND_GRACE"), actions(detail));
    }

    @Test
    void detailWithoutInvoices() throws Exception {
        JsonNode detail = json(SUBSCRIPTIONS + "/" + trial);
        assertTrue(detail.get("late").isNull());
        assertTrue(detail.get("openInvoice").isNull());
        assertTrue(detail.get("lastPaymentId").isNull());
        assertTrue(detail.get("events").isEmpty());
    }

    @Test
    void events() throws Exception {
        // Saved together: the invoice, then its payment
        long paid = invoice(trial, "PAID", "29", 0, days(-3));
        payment(paid, null, "4242", days(-3));
        audit(trial, "EXTEND_GRACE", "{\"reason\":\"Waits for a card\",\"status\":\"secret-before\"}", days(-2));
        audit(trial, "CHANGE_PLAN", "an old plain text", days(-1));
        audit(trial, "CANCEL_SUBSCRIPTION", null, now);
        // Another subscription and another target type are not in it
        audit(late, "CHANGE_PLAN", "{}", now);
        jdbc.update("insert into audit_logs (admin_id, action, target_type, target_id) "
                + "values (?, 'SUSPEND_USER', 'USER', ?)", adminId, trial);

        String body = body(SUBSCRIPTIONS + "/" + trial);
        assertFalse(body.contains("secret-before") || body.contains("plain text"));
        JsonNode events = json(SUBSCRIPTIONS + "/" + trial).get("events");
        List<String> types = new ArrayList<>();
        events.forEach(event -> types.add(event.get("type").asString()));
        assertEquals(List.of("CANCEL_SUBSCRIPTION", "CHANGE_PLAN", "EXTEND_GRACE", "PAYMENT_SUCCEEDED",
                "INVOICE_CREATED"), types);
        assertEquals(Set.of("type", "at", "adminName", "reason"), fieldNames(events.get(2)));
        assertEquals("Waits for a card", events.get(2).get("reason").asString());
        assertEquals("T74x s3a.finance", events.get(2).get("adminName").asString());
        assertTrue(events.get(0).get("reason").isNull());
        assertTrue(events.get(1).get("reason").isNull());
        assertEquals(Set.of("type", "at", "amount", "failureCode", "invoiceId"), fieldNames(events.get(3)));
        assertEquals(paid, events.get(3).get("invoiceId").asLong());
    }

    @Test
    void onlyTheNewest50Events() throws Exception {
        for (int i = 0; i < 51; i++) {
            audit(trial, "CHANGE_PLAN", "{\"reason\":\"" + i + "\"}", days(-60).plus(i, ChronoUnit.HOURS));
        }
        JsonNode events = json(SUBSCRIPTIONS + "/" + trial).get("events");
        assertEquals(50, events.size());
        assertEquals("50", events.get(0).get("reason").asString());
        assertEquals("1", events.get(49).get("reason").asString());
    }

    @Test
    void allowedActionsOfRunningPlans() throws Exception {
        List<String> running = List.of("CHANGE_PLAN", "CANCEL_SUBSCRIPTION");
        assertEquals(running, actionsOf(trial));
        assertEquals(running, actionsOf(plan("Active", "ACTIVE", days(5), null)));

        long cancelled = plan("Cancelled", "ACTIVE", days(5), null);
        jdbc.update("update subscriptions set cancel_at_period_end = true where id = ?", cancelled);
        assertEquals(List.of(), actionsOf(cancelled));

        // The job did not run yet
        assertEquals(List.of(), actionsOf(plan("Trial Over", "TRIALING", days(-1), null)));
        assertEquals(List.of(), actionsOf(plan("Period Over", "ACTIVE", days(-1), null)));
        assertEquals(List.of(), actionsOf(plan("Grace Over", "PAST_DUE", days(-4), days(-1))));
        assertEquals(List.of(), actionsOf(plan("Status Cancelled", "CANCELLED", days(5), null)));
    }

    @Test
    void reactivateOnlyAfterALatePayment() throws Exception {
        long expired = plan("Expired Late", "EXPIRED", days(-4), null);
        invoice(expired, "PAID", "29", 0, days(-40));
        invoice(expired, "FAILED", "29", 3, days(-4));
        assertEquals(List.of("REACTIVATE_SUBSCRIPTION"), actionsOf(expired));
        // A new checkout does not change it
        invoice(expired, "PENDING", "29", 0, days(-1));
        assertEquals(List.of("REACTIVATE_SUBSCRIPTION"), actionsOf(expired));

        long cancelled = plan("Expired Cancelled", "EXPIRED", days(-4), null);
        invoice(cancelled, "PAID", "29", 0, days(-34));
        assertEquals(List.of(), actionsOf(cancelled));

        long noCharge = plan("Expired Unpaid Checkout", "EXPIRED", days(-4), null);
        invoice(noCharge, "FAILED", "29", 0, days(-5));
        assertEquals(List.of(), actionsOf(noCharge));

        assertEquals(List.of(), actionsOf(plan("Expired Trial", "EXPIRED", days(-4), null)));
    }

    @Test
    void noActionsForASuspendedOwner() throws Exception {
        jdbc.update("update users set status = 'SUSPENDED' where id = ?", lateOwner);
        assertEquals(List.of(), actionsOf(late));
        assertEquals("SUSPENDED", json(SUBSCRIPTIONS + "/" + late).get("owner").get("status").asString());
    }

    @Test
    void unknownIdIs404() throws Exception {
        expectError(admin(SUBSCRIPTIONS + "/" + Long.MAX_VALUE), 404, "SUBSCRIPTION_NOT_FOUND");
        expectError(admin(SUBSCRIPTIONS + "/abc"), 404, "NOT_FOUND");
        expectError(admin(SUBSCRIPTIONS + "/99999999999999999999"), 400, "VALIDATION_FAILED");
    }

    @Test
    void plans() throws Exception {
        long trials = subscribers("TRIAL");
        long pro = subscribers("PRO");
        long starter = subscribers("STARTER");
        subscription(owner("S3a Pro"), "PRO", "ACTIVE", days(5), null);
        subscription(owner("S3a Old"), "PRO", "EXPIRED", days(-5), null);
        subscription(owner("S3a New"), "TRIAL", "TRIALING", days(5), null);

        assertEquals(trials + 1, subscribers("TRIAL"));
        assertEquals(pro + 1, subscribers("PRO"));
        assertEquals(starter, subscribers("STARTER"));
        JsonNode items = json(PLANS).get("items");
        assertEquals(Set.of("code", "name", "priceMonthly", "listingLimit", "trialDays", "subscribers"),
                fieldNames(items.get(0)));
        assertEquals("TRIAL", items.get(0).get("code").asString());
        assertEquals("PRO", items.get(2).get("code").asString());
    }

    @Test
    void noFullCardNumberInAnyAnswer() throws Exception {
        payment(openInvoice, "CARD_DECLINED", "0002", now);
        Pattern cardNumber = Pattern.compile("(\\d[ -]?){13,19}");
        for (String url : List.of(SUBSCRIPTIONS + "?q=s3a", SUBSCRIPTIONS + "/stats", SUBSCRIPTIONS + "/" + late,
                INVOICES + "?q=s3a", INVOICES + "/stats", INVOICES + "/" + openInvoice, PLANS)) {
            // Dates and the random reference are not card numbers
            String body = body(url).replaceAll("\"(\\d{4}-\\d\\d-\\d\\d[^\"]*|TEST-[^\"]*)\"", "\"\"");
            assertFalse(cardNumber.matcher(body).find(), url);
        }
    }

    private static Instant instant(JsonNode node, String field) {
        return Instant.parse(node.get(field).asString());
    }

    private Instant days(int days) {
        return now.plus(days, ChronoUnit.DAYS);
    }

    private long plan(String name, String status, Instant end, Instant graceUntil) {
        return subscription(owner("S3a " + name), "PRO", status, end, graceUntil);
    }

    private void audit(long subscriptionId, String action, String detail, Instant at) {
        jdbc.update("insert into audit_logs (admin_id, action, target_type, target_id, detail, created_at) "
                + "values (?, ?, 'SUBSCRIPTION', ?, ?, ?)", adminId, action, subscriptionId, detail, time(at));
    }

    private List<Long> ids(String query) throws Exception {
        return idsOf(json(SUBSCRIPTIONS + "?" + query));
    }

    private static List<Long> idsOf(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        page.get("items").forEach(item -> ids.add(item.get("id").asLong()));
        return ids;
    }

    private List<String> actionsOf(long subscriptionId) throws Exception {
        return actions(json(SUBSCRIPTIONS + "/" + subscriptionId));
    }

    private static List<String> actions(JsonNode detail) {
        List<String> actions = new ArrayList<>();
        detail.get("allowedActions").forEach(action -> actions.add(action.asString()));
        return actions;
    }

    private long subscribers(String planCode) throws Exception {
        for (JsonNode plan : json(PLANS).get("items")) {
            if (plan.get("code").asString().equals(planCode)) {
                return plan.get("subscribers").asLong();
            }
        }
        throw new AssertionError("No plan " + planCode);
    }

    private static long delta(JsonNode before, JsonNode after, String field) {
        return after.get(field).asLong() - before.get(field).asLong();
    }

    private static BigDecimal money(JsonNode node, String field) {
        return node.get(field).decimalValue();
    }
}
