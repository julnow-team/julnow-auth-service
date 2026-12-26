package com.julnow.auth.service.service;

import com.julnow.auth.model.dto.response.PageResponse;
import com.julnow.auth.model.dto.response.payment.InvoiceDetailResponse;
import com.julnow.auth.model.dto.response.payment.InvoiceResponse;
import com.julnow.auth.model.dto.response.payment.PayResponse;
import com.julnow.auth.model.subscription.TrialEndResult;

public interface InvoiceService {

    InvoiceResponse checkout(Long userId, String planCode);

    PayResponse pay(Long userId, Long invoiceId, Long paymentMethodId);

    // For the billing job. Charges STARTER when the trial is over, or ends the plan when there is no card
    TrialEndResult endTrial(Long userId);

    PageResponse<InvoiceResponse> findAll(Long userId, int page, int size);

    InvoiceDetailResponse find(Long userId, Long id);
}
