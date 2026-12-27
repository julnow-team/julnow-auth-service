package com.julnow.auth.mapper.subscription;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.julnow.auth.model.subscription.PlanCount;
import com.julnow.auth.model.subscription.SubscriptionEvent;
import com.julnow.auth.model.subscription.SubscriptionFilter;
import com.julnow.auth.model.subscription.SubscriptionListItem;
import com.julnow.auth.model.subscription.SubscriptionStats;

// SQL is in resources/mybatis/subscription/AdminSubscriptionMapper.xml. Deleted owners are never in the result
@Mapper
public interface AdminSubscriptionMapper {

    // Newest first
    List<SubscriptionListItem> findAll(@Param("filter") SubscriptionFilter filter, @Param("limit") int limit,
                                       @Param("offset") long offset);

    // Same filters as findAll
    long countAll(@Param("filter") SubscriptionFilter filter);

    Optional<SubscriptionListItem> findById(Long id);

    // Renewals after now and not after until
    SubscriptionStats countStats(@Param("now") Instant now, @Param("until") Instant until);

    // Sum of the invoices paid since the given time
    BigDecimal sumPaidSince(Instant since);

    // Only code and count, plans without a subscriber are not in the result
    List<PlanCount> countSubscribers();

    // Newest first
    List<SubscriptionEvent> findEvents(@Param("subscriptionId") Long subscriptionId, @Param("limit") int limit);
}
