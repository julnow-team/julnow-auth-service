package com.julnow.auth.service.serviceImpl;

import java.time.Clock;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.julnow.auth.client.ListingCallResult;
import com.julnow.auth.client.ListingClient;
import com.julnow.auth.mapper.subscription.SubscriptionMapper;
import com.julnow.auth.model.dto.response.payment.BillingRunResponse;
import com.julnow.auth.model.subscription.BillingResult;
import com.julnow.auth.service.service.BillingService;
import com.julnow.auth.service.service.InvoiceService;

// No transaction here: every owner has an own one, and listing-service is called after the commit
@Service
public class BillingServiceImpl implements BillingService {

    private static final Logger log = LoggerFactory.getLogger(BillingServiceImpl.class);

    // Calls in a row without an answer before a run stops calling
    private static final int MAX_NO_ANSWER = 3;

    private final SubscriptionMapper subscriptionMapper;
    private final InvoiceService invoiceService;
    private final ListingClient listingClient;
    private final Clock clock;

    public BillingServiceImpl(SubscriptionMapper subscriptionMapper, InvoiceService invoiceService,
                              ListingClient listingClient, Clock clock) {
        this.subscriptionMapper = subscriptionMapper;
        this.invoiceService = invoiceService;
        this.listingClient = listingClient;
        this.clock = clock;
    }

    @Scheduled(cron = "${julnow.billing.cron}")
    public void runEveryHour() {
        run();
    }

    // Safe to run twice, also at the same time
    @Override
    public BillingRunResponse run() {
        Map<BillingResult, Integer> counts = new EnumMap<>(BillingResult.class);
        for (Long ownerId : subscriptionMapper.findOwnersToBill(clock.instant())) {
            try {
                BillingResult result = invoiceService.billOwner(ownerId);
                counts.merge(result, 1, Integer::sum);
                if (result != BillingResult.SKIPPED) {
                    log.info("Billing of owner {}: {}", ownerId, result);
                }
            } catch (RuntimeException e) {
                // The next owners still get their turn, this one is tried again in the next run
                log.error("Could not bill owner {}", ownerId, e);
            }
        }
        int listingCallsFailed = updateListings();
        return new BillingRunResponse(counts.getOrDefault(BillingResult.CHARGED, 0),
                counts.getOrDefault(BillingResult.FAILED, 0), counts.getOrDefault(BillingResult.EXPIRED, 0),
                listingCallsFailed);
    }

    // Sent again in every run, so a call that failed is repaired. listing-service ignores what is already done.
    // Reinstate goes first, an owner who paid should not wait
    private int updateListings() {
        Map<Long, Function<Long, ListingCallResult>> calls = new LinkedHashMap<>();
        subscriptionMapper.findActiveOwners().forEach(ownerId -> calls.put(ownerId, listingClient::reinstate));
        subscriptionMapper.findExpiredOwners().forEach(ownerId -> calls.put(ownerId, listingClient::pause));

        int failed = 0;
        int noAnswer = 0;
        for (Map.Entry<Long, Function<Long, ListingCallResult>> call : calls.entrySet()) {
            ListingCallResult result = call.getValue().apply(call.getKey());
            failed += result == ListingCallResult.OK ? 0 : 1;
            noAnswer = result == ListingCallResult.NO_ANSWER ? noAnswer + 1 : 0;
            if (noAnswer == MAX_NO_ANSWER) {
                log.warn("listing-service does not answer, the next run tries again");
                break;
            }
        }
        return failed;
    }
}
