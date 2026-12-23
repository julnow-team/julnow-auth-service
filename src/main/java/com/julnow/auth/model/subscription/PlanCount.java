package com.julnow.auth.model.subscription;

import java.math.BigDecimal;

// Subscriptions of one plan, for the admin Overview
public class PlanCount {

    private String code;

    private BigDecimal price;

    private long count;

    protected PlanCount() {
    }

    public String getCode() {
        return code;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public long getCount() {
        return count;
    }
}
