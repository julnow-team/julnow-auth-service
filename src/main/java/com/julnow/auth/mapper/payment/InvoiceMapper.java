package com.julnow.auth.mapper.payment;

import java.util.List;
import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.julnow.auth.model.payment.Invoice;

// SQL is in resources/mybatis/payment/InvoiceMapper.xml
@Mapper
public interface InvoiceMapper {

    // Newest first
    List<Invoice> findByUserId(@Param("userId") Long userId, @Param("limit") int limit, @Param("offset") long offset);

    long countByUserId(Long userId);

    Optional<Invoice> findById(@Param("id") Long id, @Param("userId") Long userId);

    // The rows stay locked until the transaction ends
    Optional<Invoice> findByIdForUpdate(@Param("id") Long id, @Param("subscriptionId") Long subscriptionId);

    // At most one, see the unique index
    Optional<Invoice> findPendingForUpdate(Long subscriptionId);

    // Without the lock, for the admin pages
    Optional<Invoice> findPending(Long subscriptionId);

    // The newest invoice that is not PENDING
    Optional<Invoice> findLastClosed(Long subscriptionId);

    // Sets id and createdAt from the database
    void insert(Invoice invoice);

    void update(Invoice invoice);
}
