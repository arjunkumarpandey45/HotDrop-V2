package com.arjun.hotdrop_backend.security.ssrf;

import java.net.InetAddress;
import java.net.URI;
import java.util.Collections;
import java.util.List;

/**
 * Result of validating a target URL against SSRF security rules.
 */
public record UrlValidationResult(
        boolean isValid,
        URI safeUri,
        String errorMessage,
        List<InetAddress> resolvedAddresses
) {
    public static UrlValidationResult valid(URI uri, List<InetAddress> addresses) {
        return new UrlValidationResult(true, uri, null, addresses != null ? addresses : Collections.emptyList());
    }

    public static UrlValidationResult invalid(String errorMessage) {
        return new UrlValidationResult(false, null, errorMessage, Collections.emptyList());
    }
}
