package com.arjun.hotdrop_backend.utils;

import com.arjun.hotdrop_backend.config.CookieProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

public final class CookieUtils {

    public static final String ACCESS_TOKEN_COOKIE = "accessToken";
    public static final String REFRESH_TOKEN_COOKIE = "refreshToken";
    public static final String ACCESS_COOKIE_PATH = "/";
    public static final String REFRESH_COOKIE_PATH = "/auth";
    public static final long DEFAULT_ACCESS_MAX_AGE_SECONDS = 15L * 60;
    public static final long DEFAULT_REFRESH_MAX_AGE_SECONDS = 7L * 24 * 60 * 60;

    private CookieUtils() {}

    public static String extractCookie(HttpServletRequest request, String name) {
        if (request == null || request.getCookies() == null) {
            return null;
        }
        for (Cookie cookie : request.getCookies()) {
            if (name.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    public static int countCookies(HttpServletRequest request, String name) {
        if (request == null || request.getCookies() == null) {
            return 0;
        }
        int count = 0;
        for (Cookie cookie : request.getCookies()) {
            if (name.equals(cookie.getName())) {
                count++;
            }
        }
        return count;
    }

    public static ResponseCookie clearLegacyRefreshTokenCookie(boolean secure, CookieProperties cookieProperties) {
        String sameSite = cookieProperties != null ? cookieProperties.getSameSite() : "Lax";
        return ResponseCookie.from(REFRESH_TOKEN_COOKIE, "")
                .maxAge(0)
                .httpOnly(true)
                .secure(secure)
                .path(ACCESS_COOKIE_PATH)
                .sameSite(sameSite)
                .build();
    }

    public static String extractAccessToken(HttpServletRequest request, String cookieToken, String authHeader) {
        if (cookieToken != null && !cookieToken.isBlank()) {
            return cookieToken;
        }
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return authHeader.substring(7).trim();
        }
        if (request != null) {
            String fromHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (fromHeader != null && fromHeader.startsWith("Bearer ")) {
                return fromHeader.substring(7).trim();
            }
            return extractCookie(request, ACCESS_TOKEN_COOKIE);
        }
        return null;
    }

    public static boolean resolveIsSecure(CookieProperties cookieProperties, HttpServletRequest request) {
        return (cookieProperties != null && cookieProperties.isSecure())
                || (request != null && request.isSecure());
    }

    public static ResponseCookie buildAccessTokenCookie(
            String token,
            long maxAgeSeconds,
            boolean secure,
            CookieProperties cookieProperties) {
        long effectiveMaxAge = maxAgeSeconds > 0 ? maxAgeSeconds : DEFAULT_ACCESS_MAX_AGE_SECONDS;
        String sameSite = cookieProperties != null ? cookieProperties.getSameSite() : "Lax";
        return ResponseCookie.from(ACCESS_TOKEN_COOKIE, token)
                .httpOnly(true)
                .secure(secure)
                .path(ACCESS_COOKIE_PATH)
                .maxAge(effectiveMaxAge)
                .sameSite(sameSite)
                .build();
    }

    public static ResponseCookie buildRefreshTokenCookie(
            String token,
            long maxAgeSeconds,
            boolean secure,
            CookieProperties cookieProperties) {
        long effectiveMaxAge = maxAgeSeconds > 0 ? maxAgeSeconds : DEFAULT_REFRESH_MAX_AGE_SECONDS;
        String sameSite = cookieProperties != null ? cookieProperties.getSameSite() : "Lax";
        return ResponseCookie.from(REFRESH_TOKEN_COOKIE, token)
                .httpOnly(true)
                .secure(secure)
                .path(REFRESH_COOKIE_PATH)
                .maxAge(effectiveMaxAge)
                .sameSite(sameSite)
                .build();
    }

    public static ResponseCookie clearAccessTokenCookie(boolean secure, CookieProperties cookieProperties) {
        String sameSite = cookieProperties != null ? cookieProperties.getSameSite() : "Lax";
        return ResponseCookie.from(ACCESS_TOKEN_COOKIE, "")
                .maxAge(0)
                .httpOnly(true)
                .secure(secure)
                .path(ACCESS_COOKIE_PATH)
                .sameSite(sameSite)
                .build();
    }

    public static ResponseCookie clearRefreshTokenCookie(boolean secure, CookieProperties cookieProperties) {
        String sameSite = cookieProperties != null ? cookieProperties.getSameSite() : "Lax";
        return ResponseCookie.from(REFRESH_TOKEN_COOKIE, "")
                .maxAge(0)
                .httpOnly(true)
                .secure(secure)
                .path(REFRESH_COOKIE_PATH)
                .sameSite(sameSite)
                .build();
    }
}
