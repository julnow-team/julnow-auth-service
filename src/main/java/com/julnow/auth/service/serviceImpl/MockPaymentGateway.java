package com.julnow.auth.service.serviceImpl;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.julnow.auth.model.payment.ChargeResult;
import com.julnow.auth.model.payment.PaymentMethod;
import com.julnow.auth.model.payment.TestCard;
import com.julnow.auth.service.service.PaymentGateway;

// No bank and no money. The test card decides the result
@Component
public class MockPaymentGateway implements PaymentGateway {

    @Override
    public ChargeResult charge(PaymentMethod method, BigDecimal amount) {
        // A card we don't know must never count as paid
        TestCard card = TestCard.findByLast4(method.getBrand(), method.getLast4()).orElse(TestCard.DECLINED);
        String reference = "MOCK-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        return new ChargeResult(reference, card.getFailure());
    }
}
