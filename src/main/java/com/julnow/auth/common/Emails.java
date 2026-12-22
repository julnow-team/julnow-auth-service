package com.julnow.auth.common;

import java.util.Locale;

// Emails are saved without spaces around them and in lower case
public final class Emails {

    private Emails() {
    }

    public static String normalize(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
