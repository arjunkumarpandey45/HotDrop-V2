package com.arjun.hotdrop_backend.utils;

public final class MaskUtils {

    private MaskUtils() {}

    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "[EMPTY_EMAIL]";
        }
        String clean = email.trim();
        int atIndex = clean.indexOf('@');
        if (atIndex <= 0) {
            return "***";
        }
        String local = clean.substring(0, atIndex);
        String domain = clean.substring(atIndex);

        if (local.length() <= 1) {
            return local + "***" + domain;
        } else if (local.length() == 2) {
            return local.charAt(0) + "***" + domain;
        } else {
            return local.charAt(0) + "***" + local.charAt(local.length() - 1) + domain;
        }
    }

    public static String maskIdentifier(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            return "[EMPTY_ID]";
        }
        String clean = identifier.trim();
        if (clean.contains("@")) {
            return maskEmail(clean);
        }
        return clean;
    }
}
