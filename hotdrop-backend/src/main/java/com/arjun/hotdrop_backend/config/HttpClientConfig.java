package com.arjun.hotdrop_backend.config;

import com.arjun.hotdrop_backend.security.ssrf.DnsResolver;
import com.arjun.hotdrop_backend.security.ssrf.SafeDnsHttpClient;
import com.arjun.hotdrop_backend.security.ssrf.SafeOutboundHttpProperties;
import com.arjun.hotdrop_backend.security.ssrf.SystemDnsResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;

/**
 * Configuration for outbound HTTP clients.
 * Provides a hardened HttpClient bean configured for SSRF defense:
 * - Connection-layer IP validation and IP pinning to defeat DNS rebinding.
 * - Automatic redirects are strictly disabled (NEVER) so all redirect hops are manually validated.
 * - Strict connection timeout is enforced.
 * - Standard TLS verification is maintained.
 */
@Configuration
public class HttpClientConfig {

    public static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(5);

    @Bean(name = {"httpClient", "safeHttpClient"}, destroyMethod = "close")
    public HttpClient httpClient(Optional<DnsResolver> dnsResolverOpt,
                                 Optional<SafeOutboundHttpProperties> propertiesOpt) {
        DnsResolver resolver = dnsResolverOpt.orElseGet(SystemDnsResolver::new);
        Duration connectTimeout = propertiesOpt
                .map(SafeOutboundHttpProperties::getConnectTimeout)
                .orElse(DEFAULT_CONNECT_TIMEOUT);
        boolean requirePinning = propertiesOpt
                .map(SafeOutboundHttpProperties::isRequirePinning)
                .orElse(false);
        return new SafeDnsHttpClient(resolver, connectTimeout, requirePinning);
    }
}
