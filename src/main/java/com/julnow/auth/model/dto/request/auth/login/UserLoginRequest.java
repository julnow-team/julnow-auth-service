package com.julnow.auth.model.dto.request.auth.login;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// login is an email or a phone
public record UserLoginRequest(
        @NotBlank @Size(max = 150) String login,
        @NotBlank @Size(max = 100) String password) {
}
