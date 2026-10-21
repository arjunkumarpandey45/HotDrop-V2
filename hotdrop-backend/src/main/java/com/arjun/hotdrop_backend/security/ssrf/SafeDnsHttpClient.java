package com.arjun.hotdrop_backend.security.ssrf;

import lombok.extern.slf4j.Slf4j;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.DefaultSchemePortResolver;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.protocol.HttpClientContext;
import org.apache.hc.client5.http.ssl.DefaultClientTlsStrategy;
import org.apache.hc.client5.http.ssl.TlsSocketStrategy;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.config.Registry;
import org.apache.hc.core5.http.config.RegistryBuilder;
import org.apache.hc.core5.pool.PoolConcurrencyPolicy;
import org.apache.hc.core5.pool.PoolReusePolicy;
import org.apache.hc.core5.util.TimeValue;
import org.apache.hc.core5.util.Timeout;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.*;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Production-grade HttpClient implementation that enforces SSRF prevention and connection-level IP pinning.
 * Extends Java's standard java.net.http.HttpClient for seamless drop-in wiring, but executes outbound requests
 * using Apache HttpComponents 5 with controlled DNS resolution, pre-socket destination checking,
 * and strict TLS SNI / certificate / hostname verification.
 */
@Slf4j
public class SafeDnsHttpClient extends HttpClient implements AutoCloseable {

    private final DnsResolver applicationDnsResolver;
    private final Duration connectTimeout;
    private final boolean requirePinning;
    private final CloseableHttpClient closeableHttpClient;

    public SafeDnsHttpClient(DnsResolver applicationDnsResolver, Duration connectTimeout) {
        this(applicationDnsResolver, connectTimeout, false);
    }

    public SafeDnsHttpClient(DnsResolver applicationDnsResolver, Duration connectTimeout, boolean requirePinning) {
        this.applicationDnsResolver = Objects.requireNonNull(applicationDnsResolver, "DnsResolver must not be null");
        this.connectTimeout = connectTimeout != null ? connectTimeout : Duration.ofSeconds(5);
        this.requirePinning = requirePinning;

        // 1. Controlled DNS resolver that validates against IpAddressClassifier and respects ConnectionPinningContext
        org.apache.hc.client5.http.DnsResolver hcDnsResolver = new org.apache.hc.client5.http.DnsResolver() {
            @Override
            public InetAddress[] resolve(String host) throws UnknownHostException {
                // Check if the current thread pinned addresses for this host
                List<InetAddress> pinned = ConnectionPinningContext.getPinnedAddresses(host);
                if (pinned != null && !pinned.isEmpty()) {
                    for (InetAddress addr : pinned) {
                        if (IpAddressClassifier.isProhibited(addr)) {
                            throw new UnknownHostException("SSRF blocked: Hostname '" + host
                                    + "' pinned to prohibited destination IP: " + addr.getHostAddress());
                        }
                    }
                    return pinned.toArray(new InetAddress[0]);
                }

                if (SafeDnsHttpClient.this.requirePinning) {
                    throw new UnknownHostException("SSRF connection blocked: Host '" + host
                            + "' requires pre-validated pinned DNS addresses, but none were found in context.");
                }

                InetAddress[] addresses = SafeDnsHttpClient.this.applicationDnsResolver.resolve(host);
                if (addresses == null || addresses.length == 0) {
                    throw new UnknownHostException("DNS resolution returned no addresses for host: " + host);
                }

                for (InetAddress addr : addresses) {
                    if (IpAddressClassifier.isProhibited(addr)) {
                        throw new UnknownHostException("SSRF blocked: Hostname '" + host
                                + "' resolved to prohibited destination IP: " + addr.getHostAddress());
                    }
                }
                return addresses;
            }

            @Override
            public String resolveCanonicalHostname(String host) {
                return host;
            }
        };

        // 2. Standard TLS Socket Strategy (preserves full certificate and hostname verification)
        Registry<TlsSocketStrategy> tlsRegistry = RegistryBuilder.<TlsSocketStrategy>create()
                .register("https", DefaultClientTlsStrategy.createDefault())
                .build();

        // 3. Hardened connection operator checking remote IP before socket creation
        HardenedHttpClientConnectionOperator connectionOperator = new HardenedHttpClientConnectionOperator(
                DefaultSchemePortResolver.INSTANCE,
                hcDnsResolver,
                tlsRegistry
        );

        // 4. Bounded connection pool manager
        PoolingHttpClientConnectionManager connectionManager = new PoolingHttpClientConnectionManager(
                connectionOperator,
                PoolConcurrencyPolicy.STRICT,
                PoolReusePolicy.LIFO,
                TimeValue.ofMinutes(1),
                null
        );
        connectionManager.setMaxTotal(50);
        connectionManager.setDefaultMaxPerRoute(10);

        // 5. Build Apache client with redirects disabled (strictly manual hop validation)
        this.closeableHttpClient = HttpClients.custom()
                .setConnectionManager(connectionManager)
                .disableRedirectHandling()
                .disableAutomaticRetries()
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setConnectTimeout(Timeout.ofMilliseconds(this.connectTimeout.toMillis()))
                        .setResponseTimeout(Timeout.ofSeconds(10))
                        .setRedirectsEnabled(false)
                        .build())
                .build();
    }

    @Override
    public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> responseHandler)
            throws IOException, InterruptedException {
        if (Thread.interrupted()) {
            throw new InterruptedException("Outbound HTTP thread was interrupted before execution");
        }

        URI uri = request.uri();
        HttpUriRequestBase hcReq = new HttpUriRequestBase(request.method(), uri);

        // Copy request headers
        request.headers().map().forEach((key, values) -> {
            if (key != null && values != null) {
                for (String val : values) {
                    hcReq.addHeader(key, val);
                }
            }
        });

        // Configure per-request timeouts
        RequestConfig.Builder configBuilder = RequestConfig.custom()
                .setConnectTimeout(Timeout.ofMilliseconds(connectTimeout.toMillis()))
                .setRedirectsEnabled(false);

        if (request.timeout().isPresent()) {
            configBuilder.setResponseTimeout(Timeout.ofMilliseconds(request.timeout().get().toMillis()));
        }
        hcReq.setConfig(configBuilder.build());

        // Attach pinned addresses to execution context
        HttpClientContext context = HttpClientContext.create();
        List<InetAddress> pinned = ConnectionPinningContext.getPinnedAddresses(request);
        if (pinned == null && uri != null && uri.getHost() != null) {
            pinned = ConnectionPinningContext.getPinnedAddresses(uri.getHost());
        }
        if (requirePinning && (pinned == null || pinned.isEmpty())) {
            throw new SecurityException("SSRF connection blocked: Outbound request to " + uri
                    + " requires pre-validated pinned DNS addresses, but none were provided.");
        }
        if (pinned != null && !pinned.isEmpty()) {
            context.setAttribute("ALLOWED_PINNED_ADDRESSES", pinned);
        }

        ClassicHttpResponse hcResp;
        try {
            hcResp = closeableHttpClient.executeOpen(null, hcReq, context);
        } catch (UnknownHostException | ConnectException | SocketTimeoutException e) {
            throw e;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Outbound request to " + uri + " failed: " + e.getMessage(), e);
        }

        int statusCode = hcResp.getCode();
        Map<String, List<String>> headerMap = new LinkedHashMap<>();
        for (org.apache.hc.core5.http.Header h : hcResp.getHeaders()) {
            headerMap.computeIfAbsent(h.getName(), k -> new ArrayList<>()).add(h.getValue());
        }
        HttpHeaders httpHeaders = HttpHeaders.of(headerMap, (k, v) -> true);

        InputStream rawStream = null;
        if (hcResp.getEntity() != null) {
            rawStream = hcResp.getEntity().getContent();
        }
        if (rawStream == null) {
            rawStream = InputStream.nullInputStream();
        }

        final InputStream contentStream = rawStream;
        InputStream wrappedStream = new FilterInputStream(contentStream) {
            private final AtomicBoolean closed = new AtomicBoolean(false);

            @Override
            public void close() throws IOException {
                if (closed.compareAndSet(false, true)) {
                    try {
                        super.close();
                    } finally {
                        hcResp.close();
                    }
                }
            }
        };

        @SuppressWarnings("unchecked")
        T body = (T) wrappedStream;

        return new SafeHttpResponseAdapter<>(statusCode, request, httpHeaders, body, uri);
    }

    @Override
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request, HttpResponse.BodyHandler<T> responseHandler) {
        if (request == null) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("HttpRequest must not be null"));
        }

        // Capture validated pinned addresses on calling thread
        List<InetAddress> pinned = ConnectionPinningContext.getPinnedAddresses(request);
        if (pinned == null && request.uri() != null && request.uri().getHost() != null) {
            pinned = ConnectionPinningContext.getPinnedAddresses(request.uri().getHost());
        }

        if (requirePinning && (pinned == null || pinned.isEmpty())) {
            return CompletableFuture.failedFuture(new SecurityException(
                    "SSRF connection blocked: Outbound async request to " + request.uri()
                            + " requires pre-validated pinned DNS addresses, but none were provided."));
        }

        final List<InetAddress> capturedPinned = (pinned != null) ? List.copyOf(pinned) : null;
        final String host = (request.uri() != null) ? request.uri().getHost() : null;

        // Wrap execution so pinned addresses are explicitly propagated into the asynchronous worker thread
        return CompletableFuture.supplyAsync(() -> {
            try (var reqScope = ConnectionPinningContext.pin(request, capturedPinned);
                 var hostScope = ConnectionPinningContext.pin(host, capturedPinned)) {
                return send(request, responseHandler);
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        }, executor().orElse(java.util.concurrent.ForkJoinPool.commonPool()));
    }

    @Override
    public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request, HttpResponse.BodyHandler<T> responseHandler, HttpResponse.PushPromiseHandler<T> pushPromiseHandler) {
        return sendAsync(request, responseHandler);
    }

    @Override
    public Optional<CookieHandler> cookieHandler() {
        return Optional.empty();
    }

    @Override
    public Optional<Duration> connectTimeout() {
        return Optional.of(connectTimeout);
    }

    @Override
    public Redirect followRedirects() {
        return Redirect.NEVER;
    }

    @Override
    public Optional<ProxySelector> proxy() {
        return Optional.empty();
    }

    @Override
    public SSLContext sslContext() {
        try {
            return SSLContext.getDefault();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public SSLParameters sslParameters() {
        return new SSLParameters();
    }

    @Override
    public Optional<Authenticator> authenticator() {
        return Optional.empty();
    }

    @Override
    public Version version() {
        return Version.HTTP_1_1;
    }

    @Override
    public Optional<Executor> executor() {
        return Optional.empty();
    }

    @Override
    public void close() {
        try {
            closeableHttpClient.close();
        } catch (IOException e) {
            log.warn("Error closing SafeDnsHttpClient: {}", e.getMessage());
        }
    }

    public boolean isRequirePinning() {
        return requirePinning;
    }

    public record SafeHttpResponseAdapter<T>(
            int statusCode,
            HttpRequest request,
            HttpHeaders headers,
            T body,
            URI uri
    ) implements HttpResponse<T> {
        @Override
        public Optional<HttpResponse<T>> previousResponse() {
            return Optional.empty();
        }

        @Override
        public Optional<SSLSession> sslSession() {
            return Optional.empty();
        }

        @Override
        public HttpClient.Version version() {
            return HttpClient.Version.HTTP_1_1;
        }
    }
}
