package com.julnow.auth.service.serviceImpl;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.common.PaymentFailedException;
import com.julnow.auth.mapper.payment.InvoiceMapper;
import com.julnow.auth.mapper.payment.PaymentMapper;
import com.julnow.auth.mapper.payment.PaymentMethodMapper;
import com.julnow.auth.mapper.subscription.PlanMapper;
import com.julnow.auth.mapper.subscription.SubscriptionMapper;
import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.dto.response.PageResponse;
import com.julnow.auth.model.dto.response.auth.upgrade.SubscriptionResponse;
import com.julnow.auth.model.dto.response.payment.InvoiceDetailResponse;
import com.julnow.auth.model.dto.response.payment.InvoiceResponse;
import com.julnow.auth.model.dto.response.payment.PayResponse;
import com.julnow.auth.model.outbox.OutboxType;
import com.julnow.auth.model.payment.ChargeResult;
import com.julnow.auth.model.payment.Invoice;
import com.julnow.auth.model.payment.InvoiceStatus;
import com.julnow.auth.model.payment.Payment;
import com.julnow.auth.model.payment.PaymentMethod;
import com.julnow.auth.model.subscription.Plan;
import com.julnow.auth.model.subscription.Subscription;
import com.julnow.auth.model.user.User;
import com.julnow.auth.service.service.InvoiceService;
import com.julnow.auth.service.service.OutboxService;
import com.julnow.auth.service.service.PaymentGateway;

// Rows are always locked in this order: user, subscription, invoice
@Service
public class InvoiceServiceImpl implements InvoiceService {

    private final InvoiceMapper invoiceMapper;
    private final PaymentMapper paymentMapper;
    private final PaymentMethodMapper paymentMethodMapper;
    private final SubscriptionMapper subscriptionMapper;
    private final PlanMapper planMapper;
    private final UserMapper userMapper;
    private final PaymentGateway paymentGateway;
    private final OutboxService outboxService;
    private final Clock clock;

    public InvoiceServiceImpl(InvoiceMapper invoiceMapper, PaymentMapper paymentMapper,
                              PaymentMethodMapper paymentMethodMapper, SubscriptionMapper subscriptionMapper,
                              PlanMapper planMapper, UserMapper userMapper, PaymentGateway paymentGateway,
                              OutboxService outboxService, Clock clock) {
        this.invoiceMapper = invoiceMapper;
        this.paymentMapper = paymentMapper;
        this.paymentMethodMapper = paymentMethodMapper;
        this.subscriptionMapper = subscriptionMapper;
        this.planMapper = planMapper;
        this.userMapper = userMapper;
        this.paymentGateway = paymentGateway;
        this.outboxService = outboxService;
        this.clock = clock;
    }

    @Override
    @Transactional
    public InvoiceResponse checkout(Long userId, String planCode) {
        AccountCheck.checkOwner(userMapper.findByIdForUpdate(userId));
        if (!Plan.STARTER.equals(planCode) && !Plan.PRO.equals(planCode)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PLAN_INVALID", "Plan must be STARTER or PRO");
        }
        Instant now = now();
        Subscription subscription = subscriptionMapper.findByUserIdForUpdate(userId).orElseThrow();
        if (!subscription.canCheckout(planCode, now)) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_SUBSCRIBED", "You already have a paid plan");
        }

        // An open invoice is used again, so an owner never has two to pay
        Invoice invoice = invoiceMapper.findPendingForUpdate(subscription.getId())
                .orElseGet(() -> Invoice.pending(subscription.getId()));
        invoice.setPlan(planMapper.findByCode(planCode).orElseThrow());
        invoice.setPeriod(subscription.nextPeriodStart(now));
        if (invoice.getId() == null) {
            invoiceMapper.insert(invoice);
        } else {
            invoiceMapper.update(invoice);
        }
        return InvoiceResponse.from(invoice);
    }

    // A failed payment stays saved when the answer is 402
    @Override
    @Transactional(noRollbackFor = PaymentFailedException.class)
    public PayResponse pay(Long userId, Long invoiceId, Long paymentMethodId) {
        User user = AccountCheck.checkOwner(userMapper.findByIdForUpdate(userId));
        // The invoice must belong to the subscription of this owner
        Subscription subscription = subscriptionMapper.findByUserIdForUpdate(userId)
                .orElseThrow(InvoiceServiceImpl::invoiceNotFound);
        Invoice invoice = invoiceMapper.findByIdForUpdate(invoiceId, subscription.getId())
                .orElseThrow(InvoiceServiceImpl::invoiceNotFound);
        PaymentMethod method = paymentMethodMapper.findById(paymentMethodId, userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_METHOD_NOT_FOUND",
                        "Card not found"));
        if (invoice.getStatus() != InvoiceStatus.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "INVOICE_NOT_PAYABLE", "This invoice can't be paid");
        }

        ChargeResult result = paymentGateway.charge(method, invoice.getAmount());
        paymentMapper.insert(Payment.of(invoice, method, result));
        sendEmail(user, invoice, method, result);
        if (result.failure() != null) {
            throw new PaymentFailedException(result.failure());
        }

        Instant now = now();
        Instant start = subscription.nextPeriodStart(now);
        invoice.setPeriod(start);
        invoice.markPaid(now);
        invoiceMapper.update(invoice);
        subscription.activate(invoice.getPlanCode(), start);
        subscriptionMapper.activate(subscription);
        return new PayResponse(InvoiceResponse.from(invoice), SubscriptionResponse.from(subscription));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<InvoiceResponse> findAll(Long userId, int page, int size) {
        AccountCheck.checkOwner(userMapper.findById(userId));
        List<InvoiceResponse> items = invoiceMapper.findByUserId(userId, size, (long) page * size).stream()
                .map(InvoiceResponse::from)
                .toList();
        return PageResponse.of(items, page, size, invoiceMapper.countByUserId(userId));
    }

    @Override
    @Transactional(readOnly = true)
    public InvoiceDetailResponse find(Long userId, Long id) {
        AccountCheck.checkOwner(userMapper.findById(userId));
        Invoice invoice = invoiceMapper.findById(id, userId).orElseThrow(InvoiceServiceImpl::invoiceNotFound);
        return InvoiceDetailResponse.from(invoice, paymentMapper.findByInvoiceId(id));
    }

    private void sendEmail(User user, Invoice invoice, PaymentMethod method, ChargeResult result) {
        String text = "$" + invoice.getAmount() + " for the " + invoice.getPlanCode() + " plan with "
                + method.getBrand() + " ending in " + method.getLast4() + ".";
        if (result.failure() == null) {
            outboxService.send(user, OutboxType.PAYMENT_SUCCEEDED, "Your JulNow payment", "We received " + text);
        } else {
            outboxService.send(user, OutboxType.PAYMENT_FAILED, "Your JulNow payment failed",
                    "We could not charge " + text + " " + result.failure().getDetail()
                            + ". Please try again or use another card.");
        }
    }

    // Postgres keeps microseconds, the answer must have the saved time
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static ApiException invoiceNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND", "Invoice not found");
    }
}
