package com.julnow.auth.mapper.auth;

import java.time.Instant;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

// SQL is in resources/mybatis/auth/RefreshTokenMapper.xml
@Mapper
public interface RefreshTokenMapper {

    // Tokens that are already revoked keep their time
    void revokeAll(@Param("userId") Long userId, @Param("revokedAt") Instant revokedAt);
}
