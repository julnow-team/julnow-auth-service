package com.julnow.auth.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MfaResendRequest(@NotBlank @Size(max = 100) String mfaToken) {
}
