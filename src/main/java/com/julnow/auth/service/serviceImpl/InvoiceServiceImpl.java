package com.julnow.auth.service.serviceImpl;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import org.springframework.context.ApplicationEventPublisher;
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
import com.julnow.auth.model.subscription.BillingResult;
import com.julnow.auth.model.subscription.Plan;
import com.julnow.auth.model.subscription.PlanPaidEvent;
import com.julnow.auth.model.subscription.Subscription;
import com.julnow.auth.model.subscription.SubscriptionStatus;
import com.julnow.auth.model.user.User;
import com.julnow.auth.model.user.UserStatus;
import com.julnow.auth.service.service.InvoiceService;
import com.julnow.auth.service.service.OutboxService;
import com.julnow.auth.service.service.PaymentGateway;

// Rows are always locked in this order: user, subscription, invoice
@Service
public class InvoiceServiceImpl implements InvoiceService {

    private static final DateTimeFormatter EMAIL_TIME = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm")
            .withZone(ZoneId.of("Asia/Phnom_Penh"));

    private final InvoiceMapper invoiceMapper;
    private final PaymentMapper paymentMapper;
    private final PaymentMethodMapper paymentMethodMapper;
    private final SubscriptionMapper subscriptionMapper;
    private final PlanMapper planMapper;
    private final UserMapper userMapper;
    private final PaymentGateway paymentGateway;
    private final OutboxService outboxService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public InvoiceServiceImpl(InvoiceMapper invoiceMapper, PaymentMapper paymentMapper,
                              PaymentMethodMapper paymentMethodMapper, SubscriptionMapper subscriptionMapper,
                              PlanMapper planMapper, UserMapper userMapper, PaymentGateway paymentGateway,
                              OutboxService outboxService, ApplicationEventPublisher eventPublisher, Clock clock) {
        this.invoiceMapper = invoiceMapper;
        this.paymentMapper = paymentMapper;
        this.paymentMethodMapper = paymentMethodMapper;
        this.subscriptionMapper = subscriptionMapper;
        this.planMapper = planMapper;
        this.userMapper = userMapper;
        this.paymentGateway = paymentGateway;
        this.outboxService = outboxService;
        this.eventPublisher = eventPublisher;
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

        Plan plan = planMapper.findByCode(planCode).orElseThrow();
        // Else an owner of PRO keeps all listings for the price of STARTER
        boolean waitsForPayment = subscription.isLate() || subscription.isPeriodOver(now);
        if (waitsForPayment && plan.getMaxActiveListings() < currentPlan(subscription).getMaxActiveListings()) {
            throw new ApiException(HttpStatus.CONFLICT, "PLAN_TOO_LOW", "Pay for the same plan or a higher one");
        }

        Invoice invoice = openInvoice(subscription);
        saveOpenInvoice(invoice, plan, subscription.nextPeriodStart(now));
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

        ChargeResult result = charge(user, subscription, invoice, method, now());
        if (result.failure() != null) {
            throw new PaymentFailedException(result.failure());
        }
        return new PayResponse(InvoiceResponse.from(invoice), SubscriptionResponse.from(subscription));
    }

    // Everything is read again under the locks, so two runs of the job never charge twice
    @Override
    @Transactional
    public BillingResult billOwner(Long userId) {
        User user = userMapper.findByIdForUpdate(userId).orElseThrow();
        Subscription subscription = subscriptionMapper.findByUserIdForUpdate(userId).orElseThrow();
        Instant now = now();
        // A suspended owner is never charged
        boolean active = user.getStatus() == UserStatus.ACTIVE;
        Optional<PaymentMethod> card = paymentMethodMapper.findByUserId(userId).stream()
                .filter(PaymentMethod::isDefault)
                .findFirst();

        if (subscription.isLate()) {
            if (!subscription.isInGrace(now)) {
                return expire(user, subscription);
            }
            return active ? retry(user, subscription, card, now) : BillingResult.SKIPPED;
        }
        if (!subscription.isPeriodOver(now)) {
            return BillingResult.SKIPPED;
        }
        boolean trialWithoutCard = subscription.getStatus() == SubscriptionStatus.TRIALING && card.isEmpty();
        if (!active || subscription.isCancelAtPeriodEnd() || trialWithoutCard) {
            return expire(user, subscription);
        }
        // Late first, a charge that works makes it ACTIVE again with 30 days from now
        subscription.markLate(now);
        subscriptionMapper.markLate(subscription);
        return chargeByJob(user, subscription, invoiceForDay(subscription, 0, now), card, now);
    }

    // One charge for each late day. A day without a run is not charged later
    private BillingResult retry(User user, Subscription subscription, Optional<PaymentMethod> card, Instant now) {
        int day = subscription.lateDay(now);
        int daysDone = invoiceMapper.findPendingForUpdate(subscription.getId())
                .map(Invoice::getAttemptCount)
                .orElse(0);
        if (daysDone > day) {
            return BillingResult.SKIPPED;
        }
        return chargeByJob(user, subscription, invoiceForDay(subscription, day, now), card, now);
    }

    private BillingResult chargeByJob(User user, Subscription subscription, Invoice invoice,
                                      Optional<PaymentMethod> card, Instant now) {
        if (card.isEmpty()) {
            outboxService.send(user, OutboxType.PAYMENT_CARD_MISSING, "Add a card to keep your JulNow plan",
                    "We could not renew the " + invoice.getPlanCode() + " plan because you have no card. "
                            + payUntil(subscription));
            return BillingResult.FAILED;
        }
        ChargeResult result = charge(user, subscription, invoice, card.get(), now);
        return result.failure() == null ? BillingResult.CHARGED : BillingResult.FAILED;
    }

    // An open invoice with another plan or amount is closed, the owner can have it on the screen
    private Invoice invoiceForDay(Subscription subscription, int day, Instant now) {
        Plan plan = planMapper.findByCode(subscription.renewalPlanCode()).orElseThrow();
        Invoice invoice = openInvoice(subscription);
        if (invoice.getId() != null && !invoice.isFor(plan)) {
            invoice.markFailed();
            invoiceMapper.update(invoice);
            invoice = Invoice.pending(subscription.getId());
        }
        invoice.markDayDone(day);
        saveOpenInvoice(invoice, plan, subscription.nextPeriodStart(now));
        return invoice;
    }

    private BillingResult expire(User user, Subscription subscription) {
        invoiceMapper.findPendingForUpdate(subscription.getId()).ifPresent(invoice -> {
            invoice.markFailed();
            invoiceMapper.update(invoice);
        });
        subscriptionMapper.expire(subscription.getId());
        if (user.getStatus() == UserStatus.ACTIVE) {
            outboxService.send(user, OutboxType.PLAN_EXPIRED, "Your JulNow plan has ended",
                    "Your " + subscription.getPlanCode() + " plan has ended and your listings are paused. "
                            + "Your bookings stay. Pay for a plan to put the listings online again.");
        }
        return BillingResult.EXPIRED;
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

    // An open invoice is used again, so an owner never has two to pay
    private Invoice openInvoice(Subscription subscription) {
        return invoiceMapper.findPendingForUpdate(subscription.getId())
                .orElseGet(() -> Invoice.pending(subscription.getId()));
    }

    private Plan currentPlan(Subscription subscription) {
        return planMapper.findByCode(subscription.getPlanCode()).orElseThrow();
    }

    private void saveOpenInvoice(Invoice invoice, Plan plan, Instant periodStart) {
        invoice.setPlan(plan);
        invoice.setPeriod(periodStart);
        if (invoice.getId() == null) {
            invoiceMapper.insert(invoice);
        } else {
            invoiceMapper.update(invoice);
        }
    }

    // Saves the payment. The invoice and the subscription change only when the charge worked
    private ChargeResult charge(User user, Subscription subscription, Invoice invoice, PaymentMethod method,
                                Instant now) {
        ChargeResult result = paymentGateway.charge(method, invoice.getAmount());
        paymentMapper.insert(Payment.of(invoice, method, result));
        sendEmail(user, subscription, invoice, method, result, now);
        if (result.failure() != null) {
            return result;
        }
        Instant start = subscription.nextPeriodStart(now);
        invoice.setPeriod(start);
        invoice.markPaid(now);
        invoiceMapper.update(invoice);
        subscription.activate(invoice.getPlanCode(), start);
        subscriptionMapper.activate(subscription);
        eventPublisher.publishEvent(new PlanPaidEvent(user.getId()));
        return result;
    }

    private void sendEmail(User user, Subscription subscription, Invoice invoice, PaymentMethod method,
                           ChargeResult result, Instant now) {
        String text = "$" + invoice.getAmount() + " for the " + invoice.getPlanCode() + " plan with "
                + method.getBrand() + " ending in " + method.getLast4() + ".";
        if (result.failure() == null) {
            outboxService.send(user, OutboxType.PAYMENT_SUCCEEDED, "Your JulNow payment", "We received " + text);
        } else {
            outboxService.send(user, OutboxType.PAYMENT_FAILED, "Your JulNow payment failed",
                    "We could not charge " + text + " " + result.failure().getDetail()
                            + ". Please try again or use another card."
                            + (subscription.isInGrace(now) ? " " + payUntil(subscription) : ""));
        }
    }

    private static String payUntil(Subscription subscription) {
        return "Pay before " + EMAIL_TIME.format(subscription.getGraceUntil()) + " to keep your listings online.";
    }

    // Postgres keeps microseconds, the answer must have the saved time
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static ApiException invoiceNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND", "Invoice not found");
    }
}
