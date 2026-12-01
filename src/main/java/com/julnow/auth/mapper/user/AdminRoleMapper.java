package com.julnow.auth.mapper.user;

import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;

import com.julnow.auth.model.user.AdminRole;

// SQL is in resources/mybatis/user/AdminRoleMapper.xml
@Mapper
public interface AdminRoleMapper {

    // The role with its permissions
    Optional<AdminRole> findByCode(String code);
}
