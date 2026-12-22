package com.julnow.auth.model.dto.request.auth.otp;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.julnow.auth.common.Emails;

// The password from the register screen. It must still be the saved one
public record OtpVerifyRequest(
        @NotBlank @Email @Size(max = 150) String email,
        @NotBlank @Pattern(regexp = "\\d{6}", message = "must be 6 digits") String code,
        @NotBlank @Size(max = 72) String password) {

    public OtpVerifyRequest {
        email = Emails.normalize(email);
    }
}
