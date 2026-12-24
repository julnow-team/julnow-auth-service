package com.julnow.auth.common;

import org.springframework.http.HttpStatus;

import com.julnow.auth.model.payment.PaymentFailure;

// The charge failed. The failed payment is already saved and must stay, so this one never rolls back
public class PaymentFailedException extends ApiException {

    public PaymentFailedException(PaymentFailure failure) {
        super(HttpStatus.PAYMENT_REQUIRED, failure.name(), failure.getDetail());
    }
}
