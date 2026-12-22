package com.julnow.auth.common;

// Cambodian phone numbers. Saved as +855..., so 012345678 and +85512345678 are the same number
public final class PhoneNumbers {

    public static final String PATTERN = "(0|\\+855)[1-9]\\d{7,8}";

    private PhoneNumbers() {
    }

    // The number must match PATTERN
    public static String normalize(String phone) {
        return phone.startsWith("0") ? "+855" + phone.substring(1) : phone;
    }
}
