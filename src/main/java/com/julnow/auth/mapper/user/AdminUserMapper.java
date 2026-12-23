package com.julnow.auth.mapper.user;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.julnow.auth.model.subscription.PlanCount;
import com.julnow.auth.model.user.OverviewStats;
import com.julnow.auth.model.user.UserFilter;
import com.julnow.auth.model.user.UserListItem;
import com.julnow.auth.model.user.UserStats;

// SQL is in resources/mybatis/user/AdminUserMapper.xml. Deleted users are never in the result
@Mapper
public interface AdminUserMapper {

    // Newest first
    List<UserListItem> findAll(@Param("filter") UserFilter filter, @Param("limit") int limit,
                               @Param("offset") long offset);

    // Same filters as findAll
    long countAll(@Param("filter") UserFilter filter);

    Optional<UserListItem> findById(Long id);

    UserStats countStats(Instant before);

    // Signups and trials since the given time, trials that end after now and not after until
    OverviewStats countOverview(@Param("since") Instant since, @Param("now") Instant now,
                                @Param("until") Instant until);

    // Every plan, also with no subscription. Highest price first
    List<PlanCount> countPlans();
}
