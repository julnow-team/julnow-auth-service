package com.julnow.auth.auth;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import jakarta.persistence.LockModeType;

public interface OtpCodeRepository extends JpaRepository<OtpCode, Long> {

    // Newest code of this mfaToken, locked so two requests can't count the same try
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<OtpCode> findFirstByMfaTokenHashOrderByIdDesc(String mfaTokenHash);
}
