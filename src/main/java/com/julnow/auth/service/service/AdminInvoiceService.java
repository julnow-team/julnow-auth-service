package com.julnow.auth.service.service;

import java.time.LocalDate;

import com.julnow.auth.model.dto.response.PageResponse;
import com.julnow.auth.model.dto.response.payment.AdminInvoiceDetailResponse;
import com.julnow.auth.model.dto.response.payment.AdminInvoiceResponse;
import com.julnow.auth.model.dto.response.payment.InvoiceStatsResponse;
import com.julnow.auth.model.payment.InvoiceStatus;
import com.julnow.auth.model.subscription.PlanFilter;

// The payment history of the admin web. from and to are days in Phnom Penh, both inside
public interface AdminInvoiceService {

    PageResponse<AdminInvoiceResponse> findAll(String q, InvoiceStatus status, PlanFilter plan, LocalDate from,
                                               LocalDate to, int page, int size);

    InvoiceStatsResponse stats(LocalDate from, LocalDate to);

    AdminInvoiceDetailResponse find(Long id);
}
