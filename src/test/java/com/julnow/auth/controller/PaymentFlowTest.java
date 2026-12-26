package com.julnow.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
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
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.julnow.auth.TestUsers;
import com.julnow.auth.service.service.OtpSender;

// Cards, checkout and pay against the local Postgres. The gateway headers are sent by hand here.
// Nothing is rolled back by the test, so a lost failed payment is seen.
// All web and SQL logs are on, to check that no card number is in them
@SpringBootTest(properties = {
        "logging.level.org.springframework.web=trace",
        "logging.level.com.julnow.auth=debug"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class PaymentFlowTest {

    private static final String CARDS = "/api/auth/me/payment-methods";
    private static final String INVOICES = "/api/subscriptions/invoices";
    private static final String OUTBOX = "/api/admin/auth/outbox";

    private static final String GOOD = "4242424242424242";
    private static final String DECLINED = "4000000000000002";
    private static final String NO_FUNDS = "4000000000009995";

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
    private JdbcTemplate jdbc;

    @Autowired
    private MutableClock clock;

    @MockitoBean
    private OtpSender otpSender;

    private long ownerId;
    private long otherId;
    private Instant trialEnd;

    @BeforeEach
    void setUp() {
        TestUsers.deleteAll(jdbc);
        clock.reset();
        trialEnd = clock.instant().plus(10, ChronoUnit.DAYS);
        ownerId = TestUsers.insert(jdbc, "Sok Dara", "OWNER");
        otherId = TestUsers.insert(jdbc, "Chan Vuthy", "OWNER");
        TestUsers.addSubscription(jdbc, ownerId, "TRIAL", "TRIALING");
        TestUsers.addSubscription(jdbc, otherId, "TRIAL", "TRIALING");
        setSubscription("TRIAL", "TRIALING", trialEnd);
    }

    @AfterEach
    void tearDown() {
        TestUsers.deleteAll(jdbc);
    }

    @Test
    void savesOnlyBrandAndLast4() throws Exception {
        add(ownerId, GOOD).andExpect(status().isCreated())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$.brand").value("VISA"))
                .andExpect(jsonPath("$.last4").value("4242"))
                .andExpect(jsonPath("$.isDefault").value(true))
                .andExpect(jsonPath("$.createdAt").exists());

        Map<String, Object> row = jdbc.queryForMap("select * from payment_methods where user_id = ?", ownerId);
        assertEquals("4242", row.get("last4"));
        assertFalse(row.toString().contains(GOOD));
    }

    @Test
    void cardNumberIsNeverLoggedOrSentBack(CapturedOutput output) throws Exception {
        String realLooking = "5105105105105100";
        String[] answers = {
                add(ownerId, GOOD).andReturn().getResponse().getContentAsString(),
                add(ownerId, GOOD).andReturn().getResponse().getContentAsString(),
                add(ownerId, realLooking).andReturn().getResponse().getContentAsString(),
                send(post(CARDS), ownerId, card(GOOD, 13, 2099)).andReturn().getResponse().getContentAsString(),
                send(post(CARDS), ownerId, "{\"cardNumber\":\"" + GOOD + "\",\"expMonth\":\"x\"}")
                        .andReturn().getResponse().getContentAsString()
        };
        String all = output.getAll() + String.join("", answers);
        // The logs are really on
        assertTrue(output.getAll().contains("payment_methods"));
        assertFalse(all.contains(GOOD));
        assertFalse(all.contains(realLooking));
    }

    @Test
    void refusesOtherAndExpiredCards() throws Exception {
        expectError(add(ownerId, "4111111111111111"), 400, "TEST_CARD_ONLY");
        expectError(send(post(CARDS), ownerId, card(GOOD, 1, 2020)), 400, "CARD_EXPIRED");
        expectError(send(post(CARDS), ownerId, "{\"expMonth\":1,\"expYear\":2099}"), 400, "VALIDATION_FAILED");

        // The month on the card still counts
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        send(post(CARDS), ownerId, card(GOOD, today.getMonthValue(), today.getYear()))
                .andExpect(status().isCreated());
        expectError(add(ownerId, GOOD), 409, "PAYMENT_METHOD_EXISTS");
    }

    @Test
    void savesAtMostFiveCards() throws Exception {
        for (int i = 1; i <= 5; i++) {
            jdbc.update("insert into payment_methods (user_id, brand, last4) values (?, 'MASTERCARD', ?)",
                    ownerId, "000" + i);
        }
        expectError(add(ownerId, GOOD), 409, "PAYMENT_METHOD_LIMIT");
    }

    // One place is left, so only one of the two cards is saved
    @Test
    void parallelAddsKeepTheLimit() throws Exception {
        for (int i = 1; i <= 4; i++) {
            jdbc.update("insert into payment_methods (user_id, brand, last4) values (?, 'MASTERCARD', ?)",
                    ownerId, "000" + i);
        }
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> adds = List.of(pool.submit(() -> addAfter(start, GOOD)),
                    pool.submit(() -> addAfter(start, DECLINED)));
            start.countDown();
            assertEquals(201 + 409, adds.get(0).get() + adds.get(1).get());
        } finally {
            pool.shutdownNow();
        }
        assertEquals(5, jdbc.queryForObject("select count(*) from payment_methods where user_id = ?",
                Integer.class, ownerId));
    }

    @Test
    void defaultCardMovesAndComesBack() throws Exception {
        long first = addCard(ownerId, GOOD);
        long second = addCard(ownerId, DECLINED);
        long third = addCard(ownerId, NO_FUNDS);

        send(put(CARDS + "/" + second + "/default"), ownerId, "").andExpect(status().isOk())
                .andExpect(jsonPath("$.isDefault").value(true));
        send(get(CARDS), ownerId, "").andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].id").value(second))
                .andExpect(jsonPath("$.items[1].id").value(third))
                .andExpect(jsonPath("$.items[1].isDefault").value(false));

        send(delete(CARDS + "/" + second), ownerId, "").andExpect(status().isNoContent());
        send(get(CARDS), ownerId, "")
                .andExpect(jsonPath("$.items[0].id").value(third))
                .andExpect(jsonPath("$.items[0].isDefault").value(true))
                .andExpect(jsonPath("$.items[1].id").value(first));
    }

    @Test
    void paidInTheTrialStartsAfterTheTrial() throws Exception {
        long card = addCard(ownerId, GOOD);
        long invoice = checkoutId("PRO");
        Instant end = trialEnd.plus(30, ChronoUnit.DAYS);

        pay(ownerId, invoice, card).andExpect(status().isOk())
                .andExpect(jsonPath("$.invoice.status").value("PAID"))
                .andExpect(jsonPath("$.invoice.amount").value(29.00))
                .andExpect(jsonPath("$.invoice.periodStart").value(day(trialEnd)))
                .andExpect(jsonPath("$.invoice.periodEnd").value(day(end)))
                .andExpect(jsonPath("$.invoice.paidAt").value(clock.instant().toString()))
                .andExpect(jsonPath("$.subscription.planCode").value("PRO"))
                .andExpect(jsonPath("$.subscription.status").value("ACTIVE"))
                .andExpect(jsonPath("$.subscription.endsAt").value(end.toString()));

        assertEquals(end, periodEnd());
        send(get(INVOICES + "/" + invoice), ownerId, "").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.payments.length()").value(1))
                .andExpect(jsonPath("$.payments[0].status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.payments[0].failureCode").isEmpty())
                .andExpect(jsonPath("$.payments[0].last4").value("4242"));
    }

    @Test
    void paymentAfterTheGraceStartsNowAndClearsTheLateFields() throws Exception {
        setSubscription("STARTER", "PAST_DUE", clock.instant().minus(2, ChronoUnit.DAYS));
        jdbc.update("update subscriptions set grace_until = ?, cancel_at_period_end = true where user_id = ?",
                Timestamp.from(clock.instant().minusSeconds(1)), ownerId);
        long card = addCard(ownerId, GOOD);
        pay(ownerId, checkoutId("STARTER"), card).andExpect(status().isOk());

        assertEquals(clock.instant().plus(30, ChronoUnit.DAYS), periodEnd());
        Map<String, Object> row = jdbc.queryForMap("select * from subscriptions where user_id = ?", ownerId);
        assertEquals("ACTIVE", row.get("status"));
        assertEquals(null, row.get("grace_until"));
        assertEquals(false, row.get("cancel_at_period_end"));
    }

    // The exception of the 402 must not roll back the failed payment
    @Test
    void failedPaymentStaysSavedAfter402() throws Exception {
        long declined = addCard(ownerId, DECLINED);
        long noFunds = addCard(ownerId, NO_FUNDS);
        long invoice = checkoutId("PRO");

        expectError(pay(ownerId, invoice, declined), 402, "CARD_DECLINED");
        expectError(pay(ownerId, invoice, noFunds), 402, "INSUFFICIENT_FUNDS");

        List<Map<String, Object>> rows = payments(invoice);
        assertEquals(2, rows.size());
        assertEquals("FAILED", rows.get(0).get("status"));
        assertEquals("CARD_DECLINED", rows.get(0).get("failure_code"));
        assertEquals("INSUFFICIENT_FUNDS", rows.get(1).get("failure_code"));
        assertEquals(2, emails("PAYMENT_FAILED"));
        // Nothing else changed, and a good card still works
        assertEquals("PENDING", invoiceStatus(invoice));
        assertEquals(trialEnd, periodEnd());
        pay(ownerId, invoice, addCard(ownerId, GOOD)).andExpect(status().isOk());
        assertEquals(1, emails("PAYMENT_SUCCEEDED"));
    }

    @Test
    void amountComesFromTheInvoice() throws Exception {
        long card = addCard(ownerId, GOOD);
        long invoice = checkoutId("PRO");
        send(post(INVOICES + "/" + invoice + "/pay"), ownerId,
                "{\"paymentMethodId\":" + card + ",\"amount\":0.01}").andExpect(status().isOk());
        assertEquals(new BigDecimal("29.00"), payments(invoice).get(0).get("amount"));
    }

    @Test
    void twoTapsChargeOnce() throws Exception {
        long card = addCard(ownerId, GOOD);
        long invoice = checkoutId("PRO");
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> taps = List.of(pool.submit(() -> tap(start, invoice, card)),
                    pool.submit(() -> tap(start, invoice, card)));
            start.countDown();
            assertEquals(200 + 409, taps.get(0).get() + taps.get(1).get());
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, payments(invoice).size());
        assertEquals(trialEnd.plus(30, ChronoUnit.DAYS), periodEnd());
        expectError(pay(ownerId, invoice, card), 409, "INVOICE_NOT_PAYABLE");
    }

    @Test
    void cardsAndInvoicesOfOthersAreNotFound() throws Exception {
        long card = addCard(ownerId, GOOD);
        long otherCard = addCard(otherId, GOOD);
        long invoice = checkoutId("PRO");

        expectError(pay(otherId, invoice, otherCard), 404, "INVOICE_NOT_FOUND");
        expectError(pay(ownerId, invoice, otherCard), 404, "PAYMENT_METHOD_NOT_FOUND");
        expectError(send(get(INVOICES + "/" + invoice), otherId, ""), 404, "INVOICE_NOT_FOUND");
        expectError(send(put(CARDS + "/" + card + "/default"), otherId, ""), 404, "PAYMENT_METHOD_NOT_FOUND");
        expectError(send(delete(CARDS + "/" + card), otherId, ""), 404, "PAYMENT_METHOD_NOT_FOUND");
        send(get(INVOICES), otherId, "").andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        assertEquals(0, payments(invoice).size());
        assertEquals("PENDING", invoiceStatus(invoice));
    }

    @Test
    void secondCheckoutUsesTheOpenInvoice() throws Exception {
        long invoice = checkoutId("PRO");
        checkout("STARTER").andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(invoice))
                .andExpect(jsonPath("$.planCode").value("STARTER"))
                .andExpect(jsonPath("$.amount").value(15.00));
        send(get(INVOICES), ownerId, "").andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].planCode").value("STARTER"));
        expectError(checkout("TRIAL"), 400, "PLAN_INVALID");
        expectError(send(post("/api/subscriptions/checkout"), ownerId, "{}"), 400, "PLAN_INVALID");
    }

    @Test
    void activePlanOnlyRenewsNearItsEnd() throws Exception {
        Instant end = clock.instant().plus(10, ChronoUnit.DAYS);
        setSubscription("STARTER", "ACTIVE", end);
        expectError(checkout("STARTER"), 409, "ALREADY_SUBSCRIBED");
        expectError(checkout("PRO"), 409, "ALREADY_SUBSCRIBED");

        clock.plus(Duration.ofDays(7));
        expectError(checkout("PRO"), 409, "ALREADY_SUBSCRIBED");
        pay(ownerId, checkoutId("STARTER"), addCard(ownerId, GOOD)).andExpect(status().isOk());
        assertEquals(end.plus(30, ChronoUnit.DAYS), periodEnd());
    }

    // The header says OWNER, the database decides
    @Test
    void onlyActiveOwners() throws Exception {
        String[] states = {"role = 'TENANT'", "role = 'OWNER', status = 'SUSPENDED'", "status = 'DELETED'"};
        int[] statuses = {403, 403, 401};
        String[] codes = {"FORBIDDEN", "ACCOUNT_SUSPENDED", "UNAUTHORIZED"};
        for (int i = 0; i < states.length; i++) {
            jdbc.update("update users set " + states[i] + " where id = ?", ownerId);
            for (ResultActions result : everyEndpoint()) {
                expectError(result, statuses[i], codes[i]);
            }
        }
        mockMvc.perform(get(CARDS)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(INVOICES)).andExpect(status().isUnauthorized());
    }

    @Test
    void outboxNeedsPaymentsView() throws Exception {
        pay(ownerId, checkoutId("PRO"), addCard(ownerId, DECLINED));

        outbox("ADMIN", "PAYMENTS_VIEW").andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].userId").value(ownerId))
                .andExpect(jsonPath("$.items[0].toEmail").value("sok.dara@users.test"))
                .andExpect(jsonPath("$.items[0].type").value("PAYMENT_FAILED"));
        expectError(outbox("ADMIN", "USERS_VIEW"), 403, "FORBIDDEN");
        expectError(outbox("OWNER", "PAYMENTS_VIEW"), 403, "FORBIDDEN");
    }

    private List<ResultActions> everyEndpoint() throws Exception {
        return List.of(add(ownerId, GOOD), send(get(CARDS), ownerId, ""),
                send(put(CARDS + "/1/default"), ownerId, ""), send(delete(CARDS + "/1"), ownerId, ""),
                checkout("PRO"), pay(ownerId, 1, 1), send(get(INVOICES), ownerId, ""),
                send(get(INVOICES + "/1"), ownerId, ""));
    }

    private int tap(CountDownLatch start, long invoice, long card) throws Exception {
        start.await();
        return pay(ownerId, invoice, card).andReturn().getResponse().getStatus();
    }

    private int addAfter(CountDownLatch start, String number) throws Exception {
        start.await();
        return add(ownerId, number).andReturn().getResponse().getStatus();
    }

    private ResultActions add(long userId, String number) throws Exception {
        return send(post(CARDS), userId, card(number, 12, 2099));
    }

    private long addCard(long userId, String number) throws Exception {
        return id(add(userId, number).andExpect(status().isCreated()));
    }

    private ResultActions checkout(String plan) throws Exception {
        return send(post("/api/subscriptions/checkout"), ownerId, "{\"planCode\":\"" + plan + "\"}");
    }

    private long checkoutId(String plan) throws Exception {
        return id(checkout(plan).andExpect(status().isOk()));
    }

    private ResultActions pay(long userId, long invoice, long card) throws Exception {
        return send(post(INVOICES + "/" + invoice + "/pay"), userId, "{\"paymentMethodId\":" + card + "}");
    }

    private ResultActions send(MockHttpServletRequestBuilder request, long userId, String body) throws Exception {
        return mockMvc.perform(request.header("X-User-Id", String.valueOf(userId)).header("X-User-Role", "OWNER")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions outbox(String role, String permission) throws Exception {
        return mockMvc.perform(get(OUTBOX).header("X-User-Id", "1").header("X-User-Role", role)
                .header("X-User-Permissions", permission));
    }

    private void expectError(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private static long id(ResultActions result) throws Exception {
        Number id = JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    private static String card(String number, int month, int year) {
        return "{\"cardNumber\":\"" + number + "\",\"expMonth\":" + month + ",\"expYear\":" + year + "}";
    }

    private static String day(Instant time) {
        return LocalDate.ofInstant(time, ZoneOffset.UTC).toString();
    }

    private void setSubscription(String plan, String status, Instant end) {
        jdbc.update("update subscriptions set plan_code = ?, status = ?, started_at = ?, current_period_end = ? "
                + "where user_id = ?", plan, status, Timestamp.from(end.minus(30, ChronoUnit.DAYS)),
                Timestamp.from(end), ownerId);
    }

    private Instant periodEnd() {
        return jdbc.queryForObject("select current_period_end from subscriptions where user_id = ?",
                Timestamp.class, ownerId).toInstant();
    }

    private String invoiceStatus(long id) {
        return jdbc.queryForObject("select status from invoices where id = ?", String.class, id);
    }

    private List<Map<String, Object>> payments(long invoice) {
        return jdbc.queryForList("select * from payments where invoice_id = ? order by id", invoice);
    }

    private int emails(String type) {
        return jdbc.queryForObject("select count(*) from outbox where user_id = ? and type = ?", Integer.class,
                ownerId, type);
    }
}
