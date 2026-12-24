package com.julnow.auth.service.service;

import com.julnow.auth.model.dto.response.PageResponse;
import com.julnow.auth.model.dto.response.payment.InvoiceDetailResponse;
import com.julnow.auth.model.dto.response.payment.InvoiceResponse;
import com.julnow.auth.model.dto.response.payment.PayResponse;

public interface InvoiceService {

    InvoiceResponse checkout(Long userId, String planCode);

    PayResponse pay(Long userId, Long invoiceId, Long paymentMethodId);

    PageResponse<InvoiceResponse> findAll(Long userId, int page, int size);

    InvoiceDetailResponse find(Long userId, Long id);
}
