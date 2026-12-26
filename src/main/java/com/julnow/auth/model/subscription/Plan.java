package com.julnow.auth.model.subscription;

import java.math.BigDecimal;

public class Plan {

    public static final String TRIAL = "TRIAL";
    public static final String STARTER = "STARTER";
    public static final String PRO = "PRO";

    private String code;

    private String name;

    private BigDecimal priceMonthly;

    private int maxActiveListings;

    private int trialDays;

    protected Plan() {
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getPriceMonthly() {
        return priceMonthly;
    }

    public int getMaxActiveListings() {
        return maxActiveListings;
    }

    public int getTrialDays() {
        return trialDays;
    }
}
