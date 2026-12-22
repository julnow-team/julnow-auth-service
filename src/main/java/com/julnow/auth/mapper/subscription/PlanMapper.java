package com.julnow.auth.mapper.subscription;

import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;

import com.julnow.auth.model.subscription.Plan;

// SQL is in resources/mybatis/subscription/PlanMapper.xml
@Mapper
public interface PlanMapper {

    Optional<Plan> findByCode(String code);
}
