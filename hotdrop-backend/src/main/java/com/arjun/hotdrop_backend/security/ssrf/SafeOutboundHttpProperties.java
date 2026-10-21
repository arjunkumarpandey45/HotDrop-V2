package com.arjun.hotdrop_backend.security.ssrf;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Configuration properties for outbound HTTP SSRF defense and resource boundaries.
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.ssrf")
public class SafeOutboundHttpProperties {

    /**
     * Timeout for establishing an initial TCP/TLS socket connection.
     */
    private Duration connectTimeout = Duration.ofSeconds(5);

    /**
     * Default per-hop timeout for outbound HTTP GET/HEAD requests.
     */
    private Duration requestTimeout = Duration.ofSeconds(10);

    /**
     * Shorter timeout for probe requests (e.g. 404 Spring Boot whitelabel check).
     */
    private Duration probeTimeout = Duration.ofMillis(1500);

    /**
     * Strict total deadline covering all redirect hops for a standard verification/HTML operation.
     */
    private Duration overallDeadline = Duration.ofSeconds(15);

    /**
     * Strict total deadline covering all redirect hops for probe operations.
     */
    private Duration probeOverallDeadline = Duration.ofMillis(2500);

    /**
     * Maximum allowed HTTP redirect hops before terminating the request.
     */
    private int maxRedirects = 5;

    /**
     * Maximum response body bytes to stream for HTML tech detection (default 2 MB).
     */
    private int maxHtmlBodyBytes = 2 * 1024 * 1024;

    /**
     * Maximum response body bytes to stream for probe detection (default 100 KB).
     */
    private int maxProbeBodyBytes = 100 * 1024;

    /**
     * Bounded maximum bytes to consume when draining redirect response bodies (default 8 KB).
     */
    private int maxDrainBytes = 8192;

    /**
     * Whether DNS pinning is strictly required for all outbound requests.
     */
    private boolean requirePinning = false;
}
