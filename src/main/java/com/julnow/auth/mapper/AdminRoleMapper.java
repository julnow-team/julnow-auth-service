package com.julnow.auth.mapper;

import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;

import com.julnow.auth.user.AdminRole;

// SQL is in resources/mapper/user/AdminRoleMapper.xml
@Mapper
public interface AdminRoleMapper {

    // The role with its permissions
    Optional<AdminRole> findByCode(String code);
}
