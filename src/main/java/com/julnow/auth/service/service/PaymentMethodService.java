package com.julnow.auth.service.service;

import com.julnow.auth.model.dto.request.payment.PaymentMethodRequest;
import com.julnow.auth.model.dto.response.payment.PaymentMethodListResponse;
import com.julnow.auth.model.dto.response.payment.PaymentMethodResponse;

public interface PaymentMethodService {

    int MAX_CARDS = 5;

    PaymentMethodListResponse findAll(Long userId);

    PaymentMethodResponse add(Long userId, PaymentMethodRequest request);

    PaymentMethodResponse setDefault(Long userId, Long id);

    void delete(Long userId, Long id);
}
