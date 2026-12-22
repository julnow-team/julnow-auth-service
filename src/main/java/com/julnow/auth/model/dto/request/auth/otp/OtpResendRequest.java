package com.julnow.auth.model.dto.request.auth.otp;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import com.julnow.auth.common.Emails;

public record OtpResendRequest(@NotBlank @Email @Size(max = 150) String email) {

    public OtpResendRequest {
        email = Emails.normalize(email);
    }
}
