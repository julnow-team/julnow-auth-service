package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

// GET /api/admin/auth/invoices. The invoices are in 2001, so no other row is in those days
class AdminInvoiceTest extends AdminBillingViewTestBase {

    private static final String THE_DAY = "from=2001-02-03&to=2001-02-03";

    private long ownerId;
    private long subscriptionId;
    // 3 February in Phnom Penh starts at 17:00 UTC the day before
    private long dayBefore;
    private long firstOfDay;
    private long lastOfDay;
    private long dayAfter;

    @BeforeEach
    void addInvoices() {
        ownerId = owner("S3a Payer");
        subscriptionId = subscription(ownerId, "PRO", "ACTIVE", now, null);
        dayBefore = invoice(subscriptionId, "PAID", "15.00", 0, Instant.parse("2001-02-02T16:59:59Z"));
        firstOfDay = invoice(subscriptionId, "PAID", "29.00", 0, Instant.parse("2001-02-02T17:00:00Z"));
        lastOfDay = invoice(subscriptionId, "FAILED", "29.00", 2, Instant.parse("2001-02-03T16:59:59Z"));
        dayAfter = invoice(subscriptionId, "PENDING", "29.00", 1, Instant.parse("2001-02-03T17:00:00Z"));
        payment(lastOfDay, "CARD_DECLINED", "0002", Instant.parse("2001-02-03T16:59:59Z"));
        payment(lastOfDay, "INSUFFICIENT_FUNDS", "9995", Instant.parse("2001-02-04T01:00:00Z"));
    }

    @Test
    void listShapeMatchesTheContract() throws Exception {
        JsonNode page = json(INVOICES + "?q=s3a.payer");
        assertEquals(Set.of("items", "page", "size", "totalItems", "totalPages"), fieldNames(page));
        assertEquals(List.of(dayAfter, lastOfDay, firstOfDay, dayBefore), idsOf(page));

        JsonNode pending = page.get("items").get(0);
        assertEquals(Set.of("id", "owner", "subscriptionId", "planCode", "amount", "status", "attemptCount",
                "createdAt", "paidAt", "lastPayment"), fieldNames(pending));
        assertEquals(Set.of("id", "fullName"), fieldNames(pending.get("owner")));
        assertEquals(subscriptionId, pending.get("subscriptionId").asLong());
        assertEquals(1, pending.get("attemptCount").asInt());
        assertTrue(pending.get("paidAt").isNull());
        assertTrue(pending.get("lastPayment").isNull());

        assertEquals("{\"status\":\"FAILED\",\"failureCode\":\"INSUFFICIENT_FUNDS\",\"brand\":\"VISA\",\"last4\":\"9995\"}",
                page.get("items").get(1).get("lastPayment").toString());
    }

    @Test
    void filters() throws Exception {
        assertEquals(List.of(lastOfDay, firstOfDay), ids(THE_DAY));
        assertEquals(List.of(firstOfDay, dayBefore), ids("q=s3a&to=2001-02-03&status=PAID"));
        assertEquals(List.of(dayAfter, lastOfDay, firstOfDay), ids("q=s3a&from=2001-02-03"));
        assertEquals(List.of(lastOfDay), ids("q=s3a&status=FAILED&plan=PRO"));
        assertEquals(List.of(), ids("q=s3a&plan=STARTER"));
        assertEquals(List.of(lastOfDay), ids("q=" + lastOfDay + "&" + THE_DAY));
        // Too big for an id, it is only searched in the name and email
        assertEquals(List.of(), ids("q=99999999999999999999999"));
    }

    @Test
    void percentAndUnderscoreAreNormalCharacters() throws Exception {
        assertEquals(List.of(), ids("q=s3a_payer"));
        assertEquals(List.of(), ids("q=s3a%payer"));
        jdbc.update("update users set full_name = 'S3a 100%_Pay' where id = ?", ownerId);
        assertEquals(List.of(lastOfDay, firstOfDay), ids("q=100%_p&" + THE_DAY));
    }

    @Test
    void paging() throws Exception {
        JsonNode page = json(INVOICES + "?q=s3a.payer&size=3&page=1");
        assertEquals(List.of(dayBefore), idsOf(page));
        assertEquals(4, page.get("totalItems").asInt());
        assertEquals(2, page.get("totalPages").asInt());
    }

    @Test
    void wrongParametersAre400() throws Exception {
        for (String query : List.of("status=REFUNDED", "status=BAD", "plan=NONE", "plan=GOLD", "from=01-02-2001",
                "from=2001-02-30", "to=abc", "from=2001-02-04&to=2001-02-03", "page=-1",
                "size=0", "size=51", "q=" + "a".repeat(101))) {
            expectError(admin(INVOICES + "?" + query), 400, "VALIDATION_FAILED");
        }
        expectError(admin(INVOICES + "/stats?from=2001-02-04&to=2001-02-03"), 400, "VALIDATION_FAILED");
        expectError(admin(INVOICES + "/stats?from=abc"), 400, "VALIDATION_FAILED");
        expectError(admin(INVOICES).param("to", "+999999999-12-31"), 400, "VALIDATION_FAILED");
    }

    @Test
    void statsOfTheSameDays() throws Exception {
        JsonNode day = json(INVOICES + "/stats?" + THE_DAY);
        assertEquals(Set.of("collected", "paidCount", "pendingCount", "failedCount"), fieldNames(day));
        assertEquals(0, new BigDecimal("29").compareTo(day.get("collected").decimalValue()));
        assertEquals(1, day.get("paidCount").asInt());
        assertEquals(0, day.get("pendingCount").asInt());
        assertEquals(1, day.get("failedCount").asInt());

        JsonNode days = json(INVOICES + "/stats?from=2001-02-01&to=2001-02-10");
        assertEquals(0, new BigDecimal("44").compareTo(days.get("collected").decimalValue()));
        assertEquals(2, days.get("paidCount").asInt());
        assertEquals(1, days.get("pendingCount").asInt());

        JsonNode none = json(INVOICES + "/stats?from=1990-01-01&to=1990-01-02");
        assertEquals(0, BigDecimal.ZERO.compareTo(none.get("collected").decimalValue()));
        assertEquals(0, none.get("paidCount").asInt());
    }

    @Test
    void detailShapeMatchesTheContract() throws Exception {
        JsonNode detail = json(INVOICES + "/" + lastOfDay);
        assertEquals(Set.of("id", "planCode", "amount", "status", "periodStart", "periodEnd", "createdAt", "paidAt",
                "payments", "subscriptionId", "attemptCount", "owner"), fieldNames(detail));
        assertEquals(Set.of("id", "fullName", "email"), fieldNames(detail.get("owner")));
        assertEquals(ownerId, detail.get("owner").get("id").asLong());
        assertEquals(2, detail.get("attemptCount").asInt());
        // Newest first, the same fields as for the owner
        JsonNode payments = detail.get("payments");
        assertEquals(2, payments.size());
        assertEquals("9995", payments.get(0).get("last4").asString());
        assertEquals(Set.of("id", "amount", "status", "failureCode", "brand", "last4", "reference", "createdAt"),
                fieldNames(payments.get(0)));
    }

    @Test
    void unknownIdIs404() throws Exception {
        expectError(admin(INVOICES + "/" + Long.MAX_VALUE), 404, "INVOICE_NOT_FOUND");
        expectError(admin(INVOICES + "/abc"), 404, "NOT_FOUND");
    }

    private List<Long> ids(String query) throws Exception {
        return idsOf(json(INVOICES + "?" + query));
    }

    private static List<Long> idsOf(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        page.get("items").forEach(item -> ids.add(item.get("id").asLong()));
        return ids;
    }
}
