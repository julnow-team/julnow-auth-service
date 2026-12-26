package com.julnow.auth.service.service;

import com.julnow.auth.model.dto.response.PageResponse;
import com.julnow.auth.model.dto.response.payment.InvoiceDetailResponse;
import com.julnow.auth.model.dto.response.payment.InvoiceResponse;
import com.julnow.auth.model.dto.response.payment.PayResponse;
import com.julnow.auth.model.subscription.BillingResult;

public interface InvoiceService {

    InvoiceResponse checkout(Long userId, String planCode);

    PayResponse pay(Long userId, Long invoiceId, Long paymentMethodId);

    // For the billing job. Renews, retries or ends the plan of one owner
    BillingResult billOwner(Long userId);

    PageResponse<InvoiceResponse> findAll(Long userId, int page, int size);

    InvoiceDetailResponse find(Long userId, Long id);
}
