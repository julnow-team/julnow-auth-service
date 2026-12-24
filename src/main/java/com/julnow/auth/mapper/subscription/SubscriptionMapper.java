package com.julnow.auth.mapper.subscription;

import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;

import com.julnow.auth.model.subscription.Subscription;

// SQL is in resources/mybatis/subscription/SubscriptionMapper.xml
@Mapper
public interface SubscriptionMapper {

    boolean existsByUserId(Long userId);

    // The row stays locked until the transaction ends
    Optional<Subscription> findByUserIdForUpdate(Long userId);

    // Sets subscription.id from the database
    void insert(Subscription subscription);

    // After a payment. Late payment and cancel are over then
    void activate(Subscription subscription);
}
