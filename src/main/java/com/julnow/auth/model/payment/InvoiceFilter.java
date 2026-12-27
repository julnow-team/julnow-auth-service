package com.julnow.auth.model.payment;

import java.time.Instant;

import com.julnow.auth.common.SearchText;
import com.julnow.auth.model.subscription.PlanFilter;

// Filters of the admin payment history, null means no filter
public class InvoiceFilter {

    // Ready for ILIKE
    private final String keyword;

    // Set when the search text is a number
    private final Long invoiceId;

    private final InvoiceStatus status;

    private final PlanFilter plan;

    // Created at or after from, and before until
    private final Instant from;

    private final Instant until;

    public InvoiceFilter(String q, InvoiceStatus status, PlanFilter plan, Instant from, Instant until) {
        String text = SearchText.clean(q);
        this.keyword = SearchText.escapeLike(text);
        this.invoiceId = toId(text);
        this.status = status;
        this.plan = plan;
        this.from = from;
        this.until = until;
    }

    // A number too big for the database is not an id
    private static Long toId(String text) {
        if (text == null || !text.matches("[0-9]+")) {
            return null;
        }
        try {
            return Long.valueOf(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public String getKeyword() {
        return keyword;
    }

    public Long getInvoiceId() {
        return invoiceId;
    }

    public InvoiceStatus getStatus() {
        return status;
    }

    public PlanFilter getPlan() {
        return plan;
    }

    public Instant getFrom() {
        return from;
    }

    public Instant getUntil() {
        return until;
    }
}
