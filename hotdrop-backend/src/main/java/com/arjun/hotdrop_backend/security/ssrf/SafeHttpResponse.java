package com.arjun.hotdrop_backend.security.ssrf;

import java.net.URI;
import java.util.Collections;
import java.util.Map;

public record SafeHttpResponse(
        int statusCode,
        Map<String, String> headers,
        Map<String, String> cookies,
        String body,
        URI finalUri
) {
    public SafeHttpResponse {
        headers = headers != null ? Collections.unmodifiableMap(headers) : Collections.emptyMap();
        cookies = cookies != null ? Collections.unmodifiableMap(cookies) : Collections.emptyMap();
    }
}
