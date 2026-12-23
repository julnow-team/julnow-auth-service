package com.julnow.auth.mapper.auth;

import java.time.Instant;
import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.julnow.auth.model.auth.OtpCode;
import com.julnow.auth.model.auth.OtpPurpose;

// SQL is in resources/mybatis/auth/OtpCodeMapper.xml
@Mapper
public interface OtpCodeMapper {

    // Sets otp.id from the database
    void insert(OtpCode otp);

    // Newest code of this mfaToken, with its user. The row stays locked until the transaction ends,
    // so two requests can't count the same try
    Optional<OtpCode> findLatestForUpdate(String mfaTokenHash);

    // Newest code of this user for one purpose. Lock the user first (UserMapper.findByIdForUpdate)
    Optional<OtpCode> findLatestByUser(@Param("userId") Long userId, @Param("purpose") OtpPurpose purpose);

    void updateAttempts(@Param("id") Long id, @Param("attempts") int attempts);

    void markUsed(@Param("id") Long id, @Param("usedAt") Instant usedAt);

    void deleteByUserId(Long userId);
}
