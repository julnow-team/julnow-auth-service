package com.julnow.auth.mapper.payment;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;

import com.julnow.auth.model.payment.Payment;

// SQL is in resources/mybatis/payment/PaymentMapper.xml. Insert only, the history never changes
@Mapper
public interface PaymentMapper {

    // Newest first
    List<Payment> findByInvoiceId(Long invoiceId);

    void insert(Payment payment);
}
