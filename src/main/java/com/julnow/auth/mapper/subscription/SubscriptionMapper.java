package com.julnow.auth.mapper.subscription;

import org.apache.ibatis.annotations.Mapper;

import com.julnow.auth.model.subscription.Subscription;

// SQL is in resources/mybatis/subscription/SubscriptionMapper.xml
@Mapper
public interface SubscriptionMapper {

    boolean existsByUserId(Long userId);

    // Sets subscription.id from the database
    void insert(Subscription subscription);
}
