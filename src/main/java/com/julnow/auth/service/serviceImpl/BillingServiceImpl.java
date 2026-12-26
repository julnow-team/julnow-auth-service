package com.julnow.auth.service.serviceImpl;

import java.time.Clock;
import java.util.EnumMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.julnow.auth.client.ListingClient;
import com.julnow.auth.mapper.subscription.SubscriptionMapper;
import com.julnow.auth.model.dto.response.payment.BillingRunResponse;
import com.julnow.auth.model.subscription.TrialEndResult;
import com.julnow.auth.service.service.BillingService;
import com.julnow.auth.service.service.InvoiceService;

// No transaction here: every owner has an own one, and listing-service is called after the commit
@Service
public class BillingServiceImpl implements BillingService {

    private static final Logger log = LoggerFactory.getLogger(BillingServiceImpl.class);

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
        Map<TrialEndResult, Integer> counts = new EnumMap<>(TrialEndResult.class);
        for (Long ownerId : subscriptionMapper.findOwnersWithEndedTrial(clock.instant())) {
            try {
                TrialEndResult result = invoiceService.endTrial(ownerId);
                counts.merge(result, 1, Integer::sum);
                if (result != TrialEndResult.SKIPPED) {
                    log.info("Trial of owner {} ended: {}", ownerId, result);
                }
            } catch (RuntimeException e) {
                // The next owners still get their turn, this one is tried again in the next run
                log.error("Could not end the trial of owner {}", ownerId, e);
            }
        }
        int listingCallsFailed = updateListings();
        return new BillingRunResponse(counts.getOrDefault(TrialEndResult.CHARGED, 0),
                counts.getOrDefault(TrialEndResult.FAILED, 0), counts.getOrDefault(TrialEndResult.EXPIRED, 0),
                listingCallsFailed);
    }

    // Sent again in every run, so a call that failed is repaired. listing-service ignores what is already done
    private int updateListings() {
        int failed = 0;
        for (Long ownerId : subscriptionMapper.findExpiredOwners()) {
            failed += listingClient.pause(ownerId) ? 0 : 1;
        }
        for (Long ownerId : subscriptionMapper.findActiveOwners()) {
            failed += listingClient.reinstate(ownerId) ? 0 : 1;
        }
        return failed;
    }
}
