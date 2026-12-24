package com.julnow.auth.model.payment;

// Same list as the CHECK on payments.failure_code. Also the error codes of a 402
public enum PaymentFailure {
    CARD_DECLINED("The card was declined"),
    INSUFFICIENT_FUNDS("Not enough money on the card");

    private final String detail;

    PaymentFailure(String detail) {
        this.detail = detail;
    }

    public String getDetail() {
        return detail;
    }
}
