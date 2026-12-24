package com.julnow.auth.mapper.payment;

import java.util.List;
import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.julnow.auth.model.payment.PaymentMethod;

// SQL is in resources/mybatis/payment/PaymentMethodMapper.xml. Always with the user id, a card has one owner
@Mapper
public interface PaymentMethodMapper {

    // The default first, then the newest
    List<PaymentMethod> findByUserId(Long userId);

    Optional<PaymentMethod> findById(@Param("id") Long id, @Param("userId") Long userId);

    // Sets id and createdAt from the database
    void insert(PaymentMethod method);

    // Call it before setDefault, a user has only one default
    void clearDefault(Long userId);

    void setDefault(@Param("id") Long id, @Param("userId") Long userId);

    void delete(@Param("id") Long id, @Param("userId") Long userId);
}
