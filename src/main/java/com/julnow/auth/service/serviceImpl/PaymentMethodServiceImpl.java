package com.julnow.auth.service.serviceImpl;

import java.time.Clock;
import java.time.YearMonth;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.mapper.payment.PaymentMethodMapper;
import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.dto.request.payment.PaymentMethodRequest;
import com.julnow.auth.model.dto.response.payment.PaymentMethodListResponse;
import com.julnow.auth.model.dto.response.payment.PaymentMethodResponse;
import com.julnow.auth.model.payment.PaymentMethod;
import com.julnow.auth.model.payment.TestCard;
import com.julnow.auth.service.service.PaymentMethodService;

// The user row is locked in every change, so the limit and the default stay right
@Service
public class PaymentMethodServiceImpl implements PaymentMethodService {

    private final PaymentMethodMapper paymentMethodMapper;
    private final UserMapper userMapper;
    private final Clock clock;

    public PaymentMethodServiceImpl(PaymentMethodMapper paymentMethodMapper, UserMapper userMapper, Clock clock) {
        this.paymentMethodMapper = paymentMethodMapper;
        this.userMapper = userMapper;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentMethodListResponse findAll(Long userId) {
        AccountCheck.checkOwner(userMapper.findById(userId));
        return new PaymentMethodListResponse(paymentMethodMapper.findByUserId(userId).stream()
                .map(PaymentMethodResponse::from)
                .toList());
    }

    @Override
    @Transactional
    public PaymentMethodResponse add(Long userId, PaymentMethodRequest request) {
        AccountCheck.checkOwner(userMapper.findByIdForUpdate(userId));
        // From here only the brand and the last 4 digits are used
        TestCard card = TestCard.findByNumber(request.cardNumber())
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "TEST_CARD_ONLY",
                        "Only the test cards work here"));
        if (YearMonth.of(request.expYear(), request.expMonth()).isBefore(YearMonth.now(clock))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CARD_EXPIRED", "This card has expired");
        }

        List<PaymentMethod> saved = paymentMethodMapper.findByUserId(userId);
        if (saved.stream().anyMatch(method -> method.getBrand() == card.getBrand()
                && method.getLast4().equals(card.getLast4()))) {
            throw new ApiException(HttpStatus.CONFLICT, "PAYMENT_METHOD_EXISTS", "This card is already saved");
        }
        if (saved.size() >= MAX_CARDS) {
            throw new ApiException(HttpStatus.CONFLICT, "PAYMENT_METHOD_LIMIT",
                    "You can save at most " + MAX_CARDS + " cards");
        }
        PaymentMethod method = PaymentMethod.of(userId, card, saved.isEmpty());
        paymentMethodMapper.insert(method);
        return PaymentMethodResponse.from(method);
    }

    @Override
    @Transactional
    public PaymentMethodResponse setDefault(Long userId, Long id) {
        AccountCheck.checkOwner(userMapper.findByIdForUpdate(userId));
        find(userId, id);
        paymentMethodMapper.clearDefault(userId);
        paymentMethodMapper.setDefault(id, userId);
        return PaymentMethodResponse.from(find(userId, id));
    }

    @Override
    @Transactional
    public void delete(Long userId, Long id) {
        AccountCheck.checkOwner(userMapper.findByIdForUpdate(userId));
        PaymentMethod method = find(userId, id);
        paymentMethodMapper.delete(id, userId);
        if (method.isDefault()) {
            // No default is left, so the first one is the newest
            paymentMethodMapper.findByUserId(userId).stream()
                    .findFirst()
                    .ifPresent(newest -> paymentMethodMapper.setDefault(newest.getId(), userId));
        }
    }

    private PaymentMethod find(Long userId, Long id) {
        return paymentMethodMapper.findById(id, userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_METHOD_NOT_FOUND",
                        "Card not found"));
    }
}
