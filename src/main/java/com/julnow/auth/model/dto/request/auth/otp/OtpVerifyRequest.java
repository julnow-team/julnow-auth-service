package com.julnow.auth.model.dto.request.auth.otp;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.julnow.auth.common.Emails;

public record OtpVerifyRequest(
        @NotBlank @Email @Size(max = 150) String email,
        @NotBlank @Pattern(regexp = "\\d{6}", message = "must be 6 digits") String code) {

    public OtpVerifyRequest {
        email = Emails.normalize(email);
    }
}
