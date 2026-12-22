package com.julnow.auth.model.dto.request.auth.register;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.julnow.auth.common.Emails;
import com.julnow.auth.common.PhoneNumbers;

// phone is optional
public record RegisterRequest(
        @NotBlank @Size(max = 100) @Pattern(regexp = "\\P{Cntrl}*", message = "has a character that is not allowed")
        String fullName,
        @NotBlank @Email @Size(max = 150) String email,
        @Pattern(regexp = PhoneNumbers.PATTERN, message = "must be a Cambodian phone number") String phone,
        @NotBlank @Size(min = 8, max = 72) String password) {

    // Spaces around a value are not an error. The password is never changed
    public RegisterRequest {
        fullName = trim(fullName);
        email = Emails.normalize(email);
        phone = trim(phone);
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
