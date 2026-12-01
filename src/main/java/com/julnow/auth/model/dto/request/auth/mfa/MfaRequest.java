package com.julnow.auth.model.dto.request.auth.mfa;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record MfaRequest(
        @NotBlank @Size(max = 100) String mfaToken,
        @NotBlank @Pattern(regexp = "\\d{6}", message = "must be 6 digits") String code) {
}
