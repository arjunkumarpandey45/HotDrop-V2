package com.arjun.hotdrop_backend.security.ssrf;

import com.arjun.hotdrop_backend.utils.UserAgentProvider;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("DNS Rebinding & Connection-Layer Enforcement Regression Tests")
class DnsRebindingRegressionTest {

    private HttpServer internalHttpServer;
    private int internalPort;
    private final AtomicInteger internalServerHits = new AtomicInteger(0);

    private UserAgentProvider userAgentProvider;

    @BeforeEach
    void setUp() throws IOException {
        // Start a mock internal server on loopback to verify that outbound connections NEVER reach it
        internalHttpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        internalPort = internalHttpServer.getAddress().getPort();
        internalHttpServer.createContext("/", exchange -> {
            internalServerHits.incrementAndGet();
            byte[] response = "INTERNAL SENSITIVE DATA".getBytes();
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(response);
            }
        });
        internalHttpServer.start();

        userAgentProvider = new UserAgentProvider();
    }

    @AfterEach
    void tearDown() {
        if (internalHttpServer != null) {
            internalHttpServer.stop(0);
        }
    }

    @Test
    @DisplayName("DNS Rebinding: Hostname changing to 127.0.0.1 at connection time must be blocked and receive 0 requests")
    void dnsRebinding_HostResolvingToLocalhostAtConnection_Blocked() throws Exception {
        // DNS simulation: Call 1 (URL validation) returns public IP (93.184.216.34)
        // Call 2 (Connection time) attempts to rebind to loopback 127.0.0.1
        final AtomicInteger dnsResolutionCount = new AtomicInteger(0);
        final InetAddress publicIp = InetAddress.getByAddress("rebind-target.com", new byte[]{93, (byte) 184, (byte) 216, 34});
        final InetAddress loopbackIp = InetAddress.getByAddress("rebind-target.com", new byte[]{127, 0, 0, 1});

        DnsResolver rebindingDnsResolver = host -> {
            if ("rebind-target.com".equalsIgnoreCase(host)) {
                int count = dnsResolutionCount.incrementAndGet();
                if (count == 1) {
                    return new InetAddress[]{publicIp};
                } else {
                    return new InetAddress[]{loopbackIp};
                }
            }
            throw new UnknownHostException("Unknown test host: " + host);
        };

        UrlSecurityValidator validator = new UrlSecurityValidator(rebindingDnsResolver);
        SafeDnsHttpClient hardenedClient = new SafeDnsHttpClient(rebindingDnsResolver, Duration.ofSeconds(2));
        SafeOutboundHttpServiceImpl service = new SafeOutboundHttpServiceImpl(validator, userAgentProvider, hardenedClient);

        // Target URL with our internal mock server port
        String targetUrl = "http://rebind-target.com:" + internalPort + "/admin";

        // Step 1: Validator alone resolves Call 1 (returns public IP 93.184.216.34) -> validation passes
        UrlValidationResult validation = validator.validate(targetUrl);
        assertThat(validation.isValid()).isTrue();
        assertThat(validation.resolvedAddresses()).containsExactly(publicIp);

        // Step 2: Outbound HTTP service executes request with connection-layer pinning & validation
        SafeHttpResponse response = service.fetchHtmlResponse(targetUrl);

        // Step 3: Assert security outcomes
        // - The internal server on 127.0.0.1 must NEVER have received a request
        assertThat(internalServerHits.get()).isEqualTo(0);
        // - The response must be safely null (connection blocked)
        assertThat(response).isNull();

        hardenedClient.close();
    }

    @Test
    @DisplayName("DNS Rebinding on link verification: checkLink must fail safely and never hit internal server")
    void checkLink_DnsRebinding_FailsSafely() throws Exception {
        final AtomicInteger dnsResolutionCount = new AtomicInteger(0);
        final InetAddress publicIp = InetAddress.getByAddress("rebind-link.com", new byte[]{93, (byte) 184, (byte) 216, 34});
        final InetAddress loopbackIp = InetAddress.getByAddress("rebind-link.com", new byte[]{127, 0, 0, 1});

        DnsResolver rebindingDnsResolver = host -> {
            if ("rebind-link.com".equalsIgnoreCase(host)) {
                int count = dnsResolutionCount.incrementAndGet();
                if (count == 1) {
                    return new InetAddress[]{publicIp};
                } else {
                    return new InetAddress[]{loopbackIp};
                }
            }
            throw new UnknownHostException("Unknown test host: " + host);
        };

        UrlSecurityValidator validator = new UrlSecurityValidator(rebindingDnsResolver);
        SafeDnsHttpClient hardenedClient = new SafeDnsHttpClient(rebindingDnsResolver, Duration.ofSeconds(2));
        SafeOutboundHttpServiceImpl service = new SafeOutboundHttpServiceImpl(validator, userAgentProvider, hardenedClient);

        String targetUrl = "http://rebind-link.com:" + internalPort + "/ping";

        LinkCheckResult result = service.checkLink(targetUrl);

        assertThat(internalServerHits.get()).isEqualTo(0);
        assertThat(result.isLive()).isFalse();

        hardenedClient.close();
    }

    @Test
    @DisplayName("Mixed DNS answers (public + private IP) must be rejected during validation and never connect")
    void mixedDnsAnswers_PublicAndPrivate_Rejected() throws Exception {
        final InetAddress publicIp = InetAddress.getByAddress("mixed-host.com", new byte[]{93, (byte) 184, (byte) 216, 34});
        final InetAddress privateIp = InetAddress.getByAddress("mixed-host.com", new byte[]{10, 0, 0, 1});

        DnsResolver mixedResolver = host -> {
            if ("mixed-host.com".equalsIgnoreCase(host)) {
                return new InetAddress[]{publicIp, privateIp};
            }
            throw new UnknownHostException("Unknown test host: " + host);
        };

        UrlSecurityValidator validator = new UrlSecurityValidator(mixedResolver);
        SafeDnsHttpClient hardenedClient = new SafeDnsHttpClient(mixedResolver, Duration.ofSeconds(2));
        SafeOutboundHttpServiceImpl service = new SafeOutboundHttpServiceImpl(validator, userAgentProvider, hardenedClient);

        String targetUrl = "http://mixed-host.com/resource";

        UrlValidationResult validation = validator.validate(targetUrl);
        assertThat(validation.isValid()).isFalse();
        assertThat(validation.errorMessage()).contains("prohibited destination IP");

        SafeHttpResponse response = service.fetchHtmlResponse(targetUrl);
        assertThat(response).isNull();

        hardenedClient.close();
    }

    @Test
    @DisplayName("ConnectionPinningContext: ThreadLocal isolation across multiple concurrent threads")
    void connectionPinningContext_ThreadLocalIsolation() throws Exception {
        InetAddress ip1 = InetAddress.getByAddress("test1.com", new byte[]{93, (byte) 184, (byte) 216, 34});
        InetAddress ip2 = InetAddress.getByAddress("test2.com", new byte[]{8, 8, 8, 8});

        Thread t1 = new Thread(() -> {
            try (var ignored = ConnectionPinningContext.pin("test1.com", List.of(ip1))) {
                assertThat(ConnectionPinningContext.getPinnedAddresses("test1.com")).containsExactly(ip1);
                assertThat(ConnectionPinningContext.getPinnedAddresses("test2.com")).isNull();
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            assertThat(ConnectionPinningContext.getPinnedAddresses("test1.com")).isNull();
        });

        Thread t2 = new Thread(() -> {
            try (var ignored = ConnectionPinningContext.pin("test2.com", List.of(ip2))) {
                assertThat(ConnectionPinningContext.getPinnedAddresses("test2.com")).containsExactly(ip2);
                assertThat(ConnectionPinningContext.getPinnedAddresses("test1.com")).isNull();
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            assertThat(ConnectionPinningContext.getPinnedAddresses("test2.com")).isNull();
        });

        t1.start();
        t2.start();
        t1.join();
        t2.join();

        assertThat(ConnectionPinningContext.getPinnedAddresses("test1.com")).isNull();
        assertThat(ConnectionPinningContext.getPinnedAddresses("test2.com")).isNull();
    }

    @Test
    @DisplayName("sendAsync: DNS rebinding during async execution is blocked and pinned addresses propagate across threads")
    void sendAsync_DnsRebinding_PinnedContextPropagatedAndBlocked() throws Exception {
        final AtomicInteger dnsResolutionCount = new AtomicInteger(0);
        final InetAddress publicIp = InetAddress.getByAddress("async-rebind.com", new byte[]{93, (byte) 184, (byte) 216, 34});
        final InetAddress loopbackIp = InetAddress.getByAddress("async-rebind.com", new byte[]{127, 0, 0, 1});

        DnsResolver rebindingDnsResolver = host -> {
            if ("async-rebind.com".equalsIgnoreCase(host)) {
                int count = dnsResolutionCount.incrementAndGet();
                if (count == 1) {
                    return new InetAddress[]{publicIp};
                } else {
                    return new InetAddress[]{loopbackIp};
                }
            }
            throw new UnknownHostException("Unknown test host: " + host);
        };

        SafeDnsHttpClient hardenedClient = new SafeDnsHttpClient(rebindingDnsResolver, Duration.ofSeconds(2));
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://async-rebind.com:" + internalPort + "/secret"))
                .GET()
                .build();

        CompletableFuture<HttpResponse<java.io.InputStream>> future;
        // Calling thread pins the validated public address
        try (var ignored = ConnectionPinningContext.pin(request, List.of(publicIp))) {
            future = hardenedClient.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream());
        }

        // Wait for async execution: it must fail because rebinding attempted to connect to loopback
        assertThatThrownBy(future::get)
                .isInstanceOf(ExecutionException.class);

        // Internal server must NEVER receive a connection
        assertThat(internalServerHits.get()).isEqualTo(0);

        hardenedClient.close();
    }

    @Test
    @DisplayName("SafeDnsHttpClient with requirePinning: unpinned async request is rejected immediately without network call")
    void sendAsync_UnpinnedRequestWhenPinningRequired_RejectedImmediately() {
        DnsResolver mockResolver = host -> new InetAddress[]{InetAddress.getLoopbackAddress()};
        SafeDnsHttpClient clientWithPinningRequired = new SafeDnsHttpClient(mockResolver, Duration.ofSeconds(2), true);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://example.com/api"))
                .GET()
                .build();

        CompletableFuture<HttpResponse<java.io.InputStream>> future =
                clientWithPinningRequired.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream());

        assertThat(future.isCompletedExceptionally()).isTrue();
        assertThatThrownBy(future::get)
                .isInstanceOf(ExecutionException.class)
                .hasCauseInstanceOf(SecurityException.class)
                .hasMessageContaining("SSRF connection blocked");

        assertThatThrownBy(() -> clientWithPinningRequired.send(request, HttpResponse.BodyHandlers.ofInputStream()))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("requires pre-validated pinned DNS addresses");

        clientWithPinningRequired.close();
    }
}
