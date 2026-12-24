package com.julnow.auth.service.service;

import java.math.BigDecimal;

import com.julnow.auth.model.payment.ChargeResult;
import com.julnow.auth.model.payment.PaymentMethod;

public interface PaymentGateway {

    ChargeResult charge(PaymentMethod method, BigDecimal amount);
}
