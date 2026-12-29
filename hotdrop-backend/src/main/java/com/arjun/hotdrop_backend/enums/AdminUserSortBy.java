package com.arjun.hotdrop_backend.enums;

import java.util.Locale;

public enum AdminUserSortBy {
    FIRST_NAME,
    LAST_NAME,
    FULL_NAME,
    HOTDROP_ID,
    EMAIL,
    LOCATION,
    CREATED_AT,
    UPDATED_AT,
    LAST_LOGIN_AT,
    NEVER_LOGGED_IN,
    POST_COUNT,
    FOLLOWER_COUNT,
    FOLLOWING_COUNT,
    ROLE,
    BANNED,
    EMAIL_VERIFIED;

    public static AdminUserSortBy fromParam(String raw) {
        if (raw == null || raw.isBlank()) {
            return CREATED_AT;
        }
        String normalized = raw.trim()
                .replace('-', '_')
                .replace('.', '_')
                .toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "FIRST_NAME", "FIRSTNAME" -> FIRST_NAME;
            case "LAST_NAME", "LASTNAME" -> LAST_NAME;
            case "FULL_NAME", "FULLNAME" -> FULL_NAME;
            case "HOTDROP_ID", "HOTDROPID" -> HOTDROP_ID;
            case "EMAIL" -> EMAIL;
            case "LOCATION" -> LOCATION;
            case "CREATED_AT", "CREATEDAT" -> CREATED_AT;
            case "UPDATED_AT", "UPDATEDAT" -> UPDATED_AT;
            case "LAST_LOGIN_AT", "LASTLOGINAT", "RECENTLY_ACTIVE" -> LAST_LOGIN_AT;
            case "NEVER_LOGGED_IN", "NEVERLOGGEDIN" -> NEVER_LOGGED_IN;
            case "POST_COUNT", "POSTCOUNT" -> POST_COUNT;
            case "FOLLOWER_COUNT", "FOLLOWERCOUNT" -> FOLLOWER_COUNT;
            case "FOLLOWING_COUNT", "FOLLOWINGCOUNT" -> FOLLOWING_COUNT;
            case "ROLE", "ROLES" -> ROLE;
            case "BANNED" -> BANNED;
            case "EMAIL_VERIFIED", "EMAILVERIFIED" -> EMAIL_VERIFIED;
            default -> throw new IllegalArgumentException("Unsupported sortBy value: " + raw.trim());
        };
    }
}
