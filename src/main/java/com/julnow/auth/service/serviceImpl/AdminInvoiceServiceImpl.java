package com.julnow.auth.service.serviceImpl;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.mapper.payment.AdminInvoiceMapper;
import com.julnow.auth.mapper.payment.PaymentMapper;
import com.julnow.auth.model.dto.response.PageResponse;
import com.julnow.auth.model.dto.response.payment.AdminInvoiceDetailResponse;
import com.julnow.auth.model.dto.response.payment.AdminInvoiceResponse;
import com.julnow.auth.model.dto.response.payment.InvoiceStatsResponse;
import com.julnow.auth.model.payment.InvoiceFilter;
import com.julnow.auth.model.payment.InvoiceListItem;
import com.julnow.auth.model.payment.InvoiceStatus;
import com.julnow.auth.model.subscription.PlanFilter;
import com.julnow.auth.service.service.AdminInvoiceService;

@Service
public class AdminInvoiceServiceImpl implements AdminInvoiceService {

    private static final ZoneId PHNOM_PENH = ZoneId.of("Asia/Phnom_Penh");

    private final AdminInvoiceMapper adminInvoiceMapper;
    private final PaymentMapper paymentMapper;

    public AdminInvoiceServiceImpl(AdminInvoiceMapper adminInvoiceMapper, PaymentMapper paymentMapper) {
        this.adminInvoiceMapper = adminInvoiceMapper;
        this.paymentMapper = paymentMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<AdminInvoiceResponse> findAll(String q, InvoiceStatus status, PlanFilter plan,
                                                      LocalDate from, LocalDate to, int page, int size) {
        if (status == InvoiceStatus.REFUNDED) {
            throw invalid("status: must be PENDING, PAID or FAILED");
        }
        if (plan == PlanFilter.NONE) {
            throw invalid("plan: must be TRIAL, STARTER or PRO");
        }
        InvoiceFilter filter = filter(q, status, plan, from, to);
        List<AdminInvoiceResponse> items = adminInvoiceMapper.findAll(filter, size, (long) page * size).stream()
                .map(AdminInvoiceResponse::from)
                .toList();
        return PageResponse.of(items, page, size, adminInvoiceMapper.countAll(filter));
    }

    @Override
    @Transactional(readOnly = true)
    public InvoiceStatsResponse stats(LocalDate from, LocalDate to) {
        return InvoiceStatsResponse.from(adminInvoiceMapper.countStats(filter(null, null, null, from, to)));
    }

    @Override
    @Transactional(readOnly = true)
    public AdminInvoiceDetailResponse find(Long id) {
        InvoiceListItem invoice = adminInvoiceMapper.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND", "Invoice not found"));
        return AdminInvoiceDetailResponse.from(invoice, paymentMapper.findByInvoiceId(id));
    }

    // The last day counts until its midnight
    private static InvoiceFilter filter(String q, InvoiceStatus status, PlanFilter plan, LocalDate from,
                                        LocalDate to) {
        checkYear("from", from);
        checkYear("to", to);
        if (from != null && to != null && from.isAfter(to)) {
            throw invalid("from: can't be after to");
        }
        Instant start = from == null ? null : from.atStartOfDay(PHNOM_PENH).toInstant();
        Instant until = to == null ? null : to.plusDays(1).atStartOfDay(PHNOM_PENH).toInstant();
        return new InvoiceFilter(q, status, plan, start, until);
    }

    // The database can't hold every year that Java can
    private static void checkYear(String name, LocalDate day) {
        if (day != null && (day.getYear() < 1 || day.getYear() > 9999)) {
            throw invalid(name + ": is not a valid date");
        }
    }

    private static ApiException invalid(String detail) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", detail);
    }
}
