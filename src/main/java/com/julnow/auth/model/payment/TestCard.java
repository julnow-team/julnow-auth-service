package com.julnow.auth.model.payment;

import java.util.Arrays;
import java.util.Optional;

// The only cards the mock gateway knows. No real card is ever accepted
public enum TestCard {
    SUCCESS("4242424242424242", CardBrand.VISA, null),
    DECLINED("4000000000000002", CardBrand.VISA, PaymentFailure.CARD_DECLINED),
    INSUFFICIENT_FUNDS("4000000000009995", CardBrand.VISA, PaymentFailure.INSUFFICIENT_FUNDS);

    private final String number;
    private final CardBrand brand;
    // Null when a charge works
    private final PaymentFailure failure;

    TestCard(String number, CardBrand brand, PaymentFailure failure) {
        this.number = number;
        this.brand = brand;
        this.failure = failure;
    }

    public static Optional<TestCard> findByNumber(String number) {
        return Arrays.stream(values()).filter(card -> card.number.equals(number)).findFirst();
    }

    // Only the last 4 digits are saved, they are different for every test card
    public static Optional<TestCard> findByLast4(CardBrand brand, String last4) {
        return Arrays.stream(values())
                .filter(card -> card.brand == brand && card.getLast4().equals(last4))
                .findFirst();
    }

    public CardBrand getBrand() {
        return brand;
    }

    public String getLast4() {
        return number.substring(number.length() - 4);
    }

    public PaymentFailure getFailure() {
        return failure;
    }
}
