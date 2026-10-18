package com.arjun.hotdrop_backend.security.ssrf;

/**
 * Service for executing secure outbound HTTP requests with centralized SSRF validation,
 * manual redirect verification, resource-consumption limits, and strict timeouts.
 */
public interface SafeOutboundHttpService {

    /**
     * Checks if a target project link is live, first attempting a HEAD request with safe redirects,
     * and falling back to a safe GET request if HEAD returns 405 Method Not Allowed or fails.
     *
     * @param url the destination URL to verify
     * @return LinkCheckResult indicating if the destination is live, status code, and final URI
     */
    LinkCheckResult checkLink(String url);

    /**
     * Safely executes an HTTP GET request to fetch HTML content for tech stack detection,
     * enforcing timeouts, body size caps, and per-hop redirect validation.
     *
     * @param url the destination URL to fetch
     * @return SafeHttpResponse containing status code, headers, cookies, and bounded body string
     */
    SafeHttpResponse fetchHtmlResponse(String url);

    /**
     * Safely executes the 404 probe request for Spring Boot whitelabel detection.
     *
     * @param probeUrl the probe URL to fetch
     * @return SafeHttpResponse or null if request failed or was rejected
     */
    SafeHttpResponse fetchProbeResponse(String probeUrl);

    /**
     * Safely pings a URL to check if it returns a 2xx or 3xx status code.
     *
     * @param url the destination URL to ping
     * @return true if destination is live, false otherwise
     */
    boolean ping(String url);
}
