package com.julnow.auth.mapper.payment;

import java.util.List;
import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;

import com.julnow.auth.model.payment.Payment;

// SQL is in resources/mybatis/payment/PaymentMapper.xml. Insert only, the history never changes
@Mapper
public interface PaymentMapper {

    // Newest first
    List<Payment> findByInvoiceId(Long invoiceId);

    // The newest payment of all invoices of the subscription
    Optional<Long> findLastIdBySubscriptionId(Long subscriptionId);

    void insert(Payment payment);
}
