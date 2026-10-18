package com.arjun.hotdrop_backend.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * Configuration for outbound HTTP clients.
 * Provides a hardened HttpClient bean configured for SSRF defense:
 * - Automatic redirects are strictly disabled (NEVER) so all redirect hops are manually validated.
 * - Strict connection timeout is enforced.
 * - Standard TLS verification is maintained.
 */
@Configuration
public class HttpClientConfig {

    public static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(5);

    @Bean(name = {"httpClient", "safeHttpClient"})
    public HttpClient httpClient() {
        return HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(DEFAULT_CONNECT_TIMEOUT)
                .build();
    }
}
