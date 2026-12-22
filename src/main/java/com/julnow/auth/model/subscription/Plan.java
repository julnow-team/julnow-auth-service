package com.julnow.auth.model.subscription;

public class Plan {

    public static final String TRIAL = "TRIAL";

    private String code;

    private String name;

    private int trialDays;

    protected Plan() {
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public int getTrialDays() {
        return trialDays;
    }
}
