package com.julnow.auth.common;

// Prepares text from a request before it goes to the database
public final class SearchText {

    private SearchText() {
    }

    // Empty gives null. Postgres can't read the character 0 in a text, so it is removed
    public static String clean(String value) {
        if (value == null) {
            return null;
        }
        String text = value.replace("\0", "").trim();
        return text.isEmpty() ? null : text;
    }

    // "50%" must look for the text 50%, not for anything that starts with 50
    public static String escapeLike(String value) {
        if (value == null) {
            return null;
        }
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
