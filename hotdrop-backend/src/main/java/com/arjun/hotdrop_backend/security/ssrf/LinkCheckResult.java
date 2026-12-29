package com.arjun.hotdrop_backend.security.ssrf;

import java.net.URI;

public record LinkCheckResult(
        boolean isLive,
        boolean verifiedViaGet,
        int statusCode,
        URI finalUri,
        String failureReason
) {
    public static LinkCheckResult live(boolean viaGet, int statusCode, URI finalUri) {
        return new LinkCheckResult(true, viaGet, statusCode, finalUri, null);
    }

    public static LinkCheckResult dead(int statusCode, URI finalUri, String failureReason) {
        return new LinkCheckResult(false, false, statusCode, finalUri, failureReason);
    }
}
