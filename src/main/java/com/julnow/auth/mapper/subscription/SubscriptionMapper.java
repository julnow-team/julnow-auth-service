package com.julnow.auth.mapper.subscription;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;

import com.julnow.auth.model.subscription.Subscription;

// SQL is in resources/mybatis/subscription/SubscriptionMapper.xml
@Mapper
public interface SubscriptionMapper {

    boolean existsByUserId(Long userId);

    Optional<Subscription> findByUserId(Long userId);

    // The row stays locked until the transaction ends
    Optional<Subscription> findByUserIdForUpdate(Long userId);

    // Sets subscription.id from the database
    void insert(Subscription subscription);

    // After a payment. Late payment and cancel are over then
    void activate(Subscription subscription);

    void expire(Long id);

    // For the billing job, user ids
    List<Long> findOwnersWithEndedTrial(Instant now);

    List<Long> findExpiredOwners();

    List<Long> findActiveOwners();
}
