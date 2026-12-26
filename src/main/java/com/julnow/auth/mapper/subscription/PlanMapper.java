package com.julnow.auth.mapper.subscription;

import java.util.List;
import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;

import com.julnow.auth.model.subscription.Plan;

// SQL is in resources/mybatis/subscription/PlanMapper.xml
@Mapper
public interface PlanMapper {

    // The cheapest first
    List<Plan> findAll();

    Optional<Plan> findByCode(String code);
}
