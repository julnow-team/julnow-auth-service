package com.julnow.auth.model.dto.request.auth.profile;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.julnow.auth.common.PhoneNumbers;

// The app sends all four fields, null clears phone, location and bio
public record ProfileRequest(
        @NotBlank @Size(max = 100) @Pattern(regexp = "\\P{Cntrl}*", message = "has a character that is not allowed")
        String fullName,
        @Pattern(regexp = PhoneNumbers.PATTERN, message = "must be a Cambodian phone number") String phone,
        @Size(max = 150) @Pattern(regexp = "\\P{Cntrl}*", message = "has a character that is not allowed")
        String location,
        // Line breaks are fine here
        @Size(max = 500) @Pattern(regexp = "[\\P{Cntrl}\\r\\n]*", message = "has a character that is not allowed")
        String bio) {

    public ProfileRequest {
        fullName = trim(fullName);
        phone = trim(phone);
        location = emptyToNull(trim(location));
        bio = emptyToNull(trim(bio));
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
