package com.julnow.auth.service.serviceImpl;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import com.julnow.auth.client.ListingClient;
import com.julnow.auth.model.subscription.PlanPaidEvent;

// Runs after the commit and in the background, so a slow listing-service never holds a payment
@Component
public class PlanPaidListener {

    private final ListingClient listingClient;

    public PlanPaidListener(ListingClient listingClient) {
        this.listingClient = listingClient;
    }

    @Async
    @TransactionalEventListener
    public void reinstateListings(PlanPaidEvent event) {
        listingClient.reinstate(event.ownerId());
    }
}
