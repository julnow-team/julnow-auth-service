package com.julnow.auth.mapper.payment;

import java.util.List;
import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.julnow.auth.model.payment.InvoiceFilter;
import com.julnow.auth.model.payment.InvoiceListItem;
import com.julnow.auth.model.payment.InvoiceStats;

// SQL is in resources/mybatis/payment/AdminInvoiceMapper.xml. Deleted owners are never in the result
@Mapper
public interface AdminInvoiceMapper {

    // Newest first
    List<InvoiceListItem> findAll(@Param("filter") InvoiceFilter filter, @Param("limit") int limit,
                                  @Param("offset") long offset);

    // Same filters as findAll
    long countAll(@Param("filter") InvoiceFilter filter);

    Optional<InvoiceListItem> findById(Long id);

    InvoiceStats countStats(@Param("filter") InvoiceFilter filter);
}
