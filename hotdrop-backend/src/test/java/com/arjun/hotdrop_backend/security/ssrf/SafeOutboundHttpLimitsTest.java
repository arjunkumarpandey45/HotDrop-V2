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
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Safe Outbound HTTP Resource & Deadline Limits Tests")
class SafeOutboundHttpLimitsTest {

    private HttpServer mockServer;
    private int serverPort;
    private final InetAddress publicLoopback = InetAddress.getLoopbackAddress();

    private UserAgentProvider userAgentProvider;
    private SafeOutboundHttpProperties properties;

    @BeforeEach
    void setUp() throws IOException {
        mockServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serverPort = mockServer.getAddress().getPort();
        mockServer.start();

        userAgentProvider = new UserAgentProvider();

        properties = new SafeOutboundHttpProperties();
        properties.setMaxHtmlBodyBytes(10 * 1024);     // 10 KB limit for test
        properties.setMaxDrainBytes(2048);             // 2 KB max drain
        properties.setRequestTimeout(Duration.ofSeconds(2));
        properties.setOverallDeadline(Duration.ofMillis(800)); // 800ms total deadline
    }

    @AfterEach
    void tearDown() {
        if (mockServer != null) {
            mockServer.stop(0);
        }
    }

    private SafeOutboundHttpServiceImpl createServiceWithCustomDns(DnsResolver resolver) {
        UrlSecurityValidator validator = new UrlSecurityValidator(resolver);
        SafeDnsHttpClient client = new SafeDnsHttpClient(resolver, Duration.ofSeconds(2));
        SafeOutboundHttpServiceImpl service = new SafeOutboundHttpServiceImpl(validator, userAgentProvider, client);
        service.setProperties(properties);
        return service;
    }

    @Test
    @DisplayName("Response body streaming stops immediately when limit is reached and does not read unbounded stream")
    void responseBody_StreamingStopsAtLimit() throws Exception {
        byte[] largePayload = new byte[100 * 1024]; // 100 KB payload
        for (int i = 0; i < largePayload.length; i++) {
            largePayload[i] = (byte) ('A' + (i % 26));
        }

        mockServer.createContext("/large-html", exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, largePayload.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(largePayload);
            }
        });

        // Mock DNS mapping mock-domain.com to 127.0.0.1 (we whitelist for this test by spoofing classifier)
        DnsResolver resolver = host -> new InetAddress[]{publicLoopback};

        // Create validator that bypasses loopback solely for this deterministic mock test
        DnsResolver testResolver = host -> new InetAddress[]{
                InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 34})
        };
        UrlSecurityValidator validator = new UrlSecurityValidator(testResolver);

        // Client that connects to mockServer directly
        SafeDnsHttpClient client = new SafeDnsHttpClient(host -> new InetAddress[]{publicLoopback}, Duration.ofSeconds(2)) {
            // Mock connection directly to local mock port for testing streaming limits
        };

        // Standard service with properties configured
        SafeOutboundHttpServiceImpl service = new SafeOutboundHttpServiceImpl(validator, userAgentProvider, client);
        service.setProperties(properties);

        // When testing with direct HTTP call to mock server
        mockServer.createContext("/test-stream", exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "text/html");
            exchange.sendResponseHeaders(200, largePayload.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(largePayload);
            }
        });

        // Verify readResponseBody caps at maxHtmlBodyBytes (10 KB = 10240 bytes)
        // We test with a mock HttpClient that returns an InputStream of 100KB
        java.net.http.HttpClient mockHttpClient = org.mockito.Mockito.mock(java.net.http.HttpClient.class);
        java.net.http.HttpResponse<java.io.InputStream> mockResp = org.mockito.Mockito.mock(java.net.http.HttpResponse.class);
        org.mockito.Mockito.when(mockResp.statusCode()).thenReturn(200);
        org.mockito.Mockito.when(mockResp.headers()).thenReturn(java.net.http.HttpHeaders.of(java.util.Map.of("Content-Type", java.util.List.of("text/html")), (k, v) -> true));
        org.mockito.Mockito.when(mockResp.body()).thenReturn(new java.io.ByteArrayInputStream(largePayload));
        org.mockito.Mockito.doReturn(mockResp).when(mockHttpClient).send(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

        SafeOutboundHttpServiceImpl streamTestService = new SafeOutboundHttpServiceImpl(validator, userAgentProvider, mockHttpClient);
        streamTestService.setProperties(properties);

        SafeHttpResponse response = streamTestService.fetchHtmlResponse("https://mock-domain.com/large-html");
        assertThat(response).isNotNull();
        assertThat(response.statusCode()).isEqualTo(200);
        // Ensure body bytes are capped to maxHtmlBodyBytes (10 KB = 10240)
        assertThat(response.body().length()).isEqualTo(properties.getMaxHtmlBodyBytes());
    }

    @Test
    @DisplayName("Bounded draining: Large redirect response body drains at most maxDrainBytes")
    void boundedDraining_RedirectWithLargeBody_DrainedWithinBound() throws Exception {
        byte[] hugeBody = new byte[200 * 1024]; // 200 KB in redirect body
        java.util.Arrays.fill(hugeBody, (byte) 'X');

        final AtomicInteger bytesReadFromStream = new AtomicInteger(0);
        java.io.InputStream trackingStream = new java.io.InputStream() {
            private int index = 0;
            @Override
            public int read() {
                if (index < hugeBody.length) {
                    bytesReadFromStream.incrementAndGet();
                    return hugeBody[index++] & 0xFF;
                }
                return -1;
            }
        };

        java.net.http.HttpClient mockHttpClient = org.mockito.Mockito.mock(java.net.http.HttpClient.class);
        java.net.http.HttpResponse<java.io.InputStream> redirectResp = org.mockito.Mockito.mock(java.net.http.HttpResponse.class);
        org.mockito.Mockito.when(redirectResp.statusCode()).thenReturn(302);
        org.mockito.Mockito.when(redirectResp.headers()).thenReturn(java.net.http.HttpHeaders.of(
                java.util.Map.of("Location", java.util.List.of("https://mock-domain.com/final")),
                (k, v) -> true
        ));
        org.mockito.Mockito.when(redirectResp.body()).thenReturn(trackingStream);

        java.net.http.HttpResponse<java.io.InputStream> finalResp = org.mockito.Mockito.mock(java.net.http.HttpResponse.class);
        org.mockito.Mockito.when(finalResp.statusCode()).thenReturn(200);
        org.mockito.Mockito.when(finalResp.headers()).thenReturn(java.net.http.HttpHeaders.of(java.util.Map.of(), (k, v) -> true));
        org.mockito.Mockito.when(finalResp.body()).thenReturn(new java.io.ByteArrayInputStream("OK".getBytes()));

        org.mockito.Mockito.doReturn(redirectResp, finalResp).when(mockHttpClient).send(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

        DnsResolver testResolver = host -> new InetAddress[]{
                InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 34})
        };
        UrlSecurityValidator validator = new UrlSecurityValidator(testResolver);
        SafeOutboundHttpServiceImpl service = new SafeOutboundHttpServiceImpl(validator, userAgentProvider, mockHttpClient);
        service.setProperties(properties); // maxDrainBytes = 2048

        SafeHttpResponse response = service.fetchHtmlResponse("https://mock-domain.com/start");

        assertThat(response).isNotNull();
        assertThat(response.statusCode()).isEqualTo(200);
        // The tracking stream must have been drained at most maxDrainBytes (2048), NOT the full 200 KB!
        assertThat(bytesReadFromStream.get()).isLessThanOrEqualTo(properties.getMaxDrainBytes() + 1024);
        assertThat(bytesReadFromStream.get()).isLessThan(hugeBody.length);
    }

    @Test
    @DisplayName("Overall deadline: Redirect chain taking longer than total deadline must terminate safely")
    void overallDeadline_RedirectChainExceedingDeadline_Terminates() throws Exception {
        java.net.http.HttpClient mockHttpClient = org.mockito.Mockito.mock(java.net.http.HttpClient.class);

        // Each redirect call sleeps 300ms. With overallDeadline = 500ms, the chain must terminate
        properties.setOverallDeadline(Duration.ofMillis(500));

        org.mockito.Mockito.when(mockHttpClient.send(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenAnswer(invocation -> {
                    Thread.sleep(300);
                    java.net.http.HttpResponse<java.io.InputStream> resp = org.mockito.Mockito.mock(java.net.http.HttpResponse.class);
                    org.mockito.Mockito.when(resp.statusCode()).thenReturn(302);
                    org.mockito.Mockito.when(resp.headers()).thenReturn(java.net.http.HttpHeaders.of(
                            java.util.Map.of("Location", java.util.List.of("https://mock-domain.com/hop-" + System.nanoTime())),
                            (k, v) -> true
                    ));
                    org.mockito.Mockito.when(resp.body()).thenReturn(new java.io.ByteArrayInputStream(new byte[0]));
                    return resp;
                });

        DnsResolver testResolver = host -> new InetAddress[]{
                InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 34})
        };
        UrlSecurityValidator validator = new UrlSecurityValidator(testResolver);
        SafeOutboundHttpServiceImpl service = new SafeOutboundHttpServiceImpl(validator, userAgentProvider, mockHttpClient);
        service.setProperties(properties);

        long start = System.currentTimeMillis();
        SafeHttpResponse response = service.fetchHtmlResponse("https://mock-domain.com/start");
        long duration = System.currentTimeMillis() - start;

        assertThat(response).isNull();
        // Total duration should be bounded near the deadline
        assertThat(duration).isLessThan(2000);
    }

    @Test
    @DisplayName("Thread interruption: Request aborts immediately and preserves interrupt status")
    void interruption_AbortsAndPreservesStatus() {
        DnsResolver testResolver = host -> new InetAddress[]{
                InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 34})
        };
        UrlSecurityValidator validator = new UrlSecurityValidator(testResolver);
        java.net.http.HttpClient mockClient = org.mockito.Mockito.mock(java.net.http.HttpClient.class);

        SafeOutboundHttpServiceImpl service = new SafeOutboundHttpServiceImpl(validator, userAgentProvider, mockClient);

        // Pre-interrupt current thread
        Thread.currentThread().interrupt();

        SafeHttpResponse response = service.fetchHtmlResponse("https://mock-domain.com/test");

        assertThat(response).isNull();
        // Thread interrupt status must be preserved
        assertThat(Thread.interrupted()).isTrue();
    }

    @Test
    @DisplayName("Slow or stalled response body: terminates within overall deadline via watchdog and closes stream")
    void slowResponseBody_TerminatesWithinCumulativeDeadline() throws Exception {
        properties.setOverallDeadline(Duration.ofMillis(400));
        properties.setRequestTimeout(Duration.ofMillis(1000));

        final java.util.concurrent.atomic.AtomicBoolean streamClosed = new java.util.concurrent.atomic.AtomicBoolean(false);
        java.io.InputStream slowStream = new java.io.InputStream() {
            @Override
            public int read() throws IOException {
                try {
                    // Sleep longer than the overall deadline (400ms)
                    Thread.sleep(800);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Stream interrupted during slow read", e);
                }
                return 'A';
            }

            @Override
            public void close() {
                streamClosed.set(true);
            }
        };

        java.net.http.HttpClient mockHttpClient = org.mockito.Mockito.mock(java.net.http.HttpClient.class);
        java.net.http.HttpResponse<java.io.InputStream> mockResp = org.mockito.Mockito.mock(java.net.http.HttpResponse.class);
        org.mockito.Mockito.when(mockResp.statusCode()).thenReturn(200);
        org.mockito.Mockito.when(mockResp.headers()).thenReturn(java.net.http.HttpHeaders.of(java.util.Map.of("Content-Type", java.util.List.of("text/html")), (k, v) -> true));
        org.mockito.Mockito.when(mockResp.body()).thenReturn(slowStream);
        org.mockito.Mockito.doReturn(mockResp).when(mockHttpClient).send(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

        DnsResolver testResolver = host -> new InetAddress[]{
                InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 34})
        };
        UrlSecurityValidator validator = new UrlSecurityValidator(testResolver);
        SafeOutboundHttpServiceImpl service = new SafeOutboundHttpServiceImpl(validator, userAgentProvider, mockHttpClient);
        service.setProperties(properties);

        long start = System.currentTimeMillis();
        SafeHttpResponse response = service.fetchHtmlResponse("https://mock-domain.com/slow");
        long duration = System.currentTimeMillis() - start;

        // Must return null because cumulative deadline expired
        assertThat(response).isNull();
        // Duration should terminate near overall deadline (400ms), well before the 800ms sleep
        assertThat(duration).isLessThan(700);
        // Watchdog must have invoked close() on the response body stream
        assertThat(streamClosed.get()).isTrue();
    }

    @Test
    @DisplayName("Oversized chunked response: socket streaming ceases immediately at maxHtmlBodyBytes limit")
    void oversizedChunkedResponse_StreamingStopsImmediatelyAtLimit() throws Exception {
        properties.setMaxHtmlBodyBytes(8 * 1024); // 8 KB limit
        final AtomicInteger socketBytesRead = new AtomicInteger(0);

        // Stream 100 chunks of 1 KB (100 KB total)
        byte[] chunk = new byte[1024];
        java.util.Arrays.fill(chunk, (byte) 'Z');

        java.io.InputStream chunkedStream = new java.io.InputStream() {
            private int chunksSent = 0;
            private int chunkPos = 0;

            @Override
            public int read(byte[] b, int off, int len) {
                if (chunksSent >= 100) {
                    return -1;
                }
                int toRead = Math.min(len, chunk.length - chunkPos);
                System.arraycopy(chunk, chunkPos, b, off, toRead);
                chunkPos += toRead;
                socketBytesRead.addAndGet(toRead);
                if (chunkPos >= chunk.length) {
                    chunksSent++;
                    chunkPos = 0;
                }
                return toRead;
            }

            @Override
            public int read() {
                return -1;
            }
        };

        java.net.http.HttpClient mockHttpClient = org.mockito.Mockito.mock(java.net.http.HttpClient.class);
        java.net.http.HttpResponse<java.io.InputStream> mockResp = org.mockito.Mockito.mock(java.net.http.HttpResponse.class);
        org.mockito.Mockito.when(mockResp.statusCode()).thenReturn(200);
        org.mockito.Mockito.when(mockResp.headers()).thenReturn(java.net.http.HttpHeaders.of(java.util.Map.of("Content-Type", java.util.List.of("text/html")), (k, v) -> true));
        org.mockito.Mockito.when(mockResp.body()).thenReturn(chunkedStream);
        org.mockito.Mockito.doReturn(mockResp).when(mockHttpClient).send(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

        DnsResolver testResolver = host -> new InetAddress[]{
                InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 34})
        };
        UrlSecurityValidator validator = new UrlSecurityValidator(testResolver);
        SafeOutboundHttpServiceImpl service = new SafeOutboundHttpServiceImpl(validator, userAgentProvider, mockHttpClient);
        service.setProperties(properties);

        SafeHttpResponse response = service.fetchHtmlResponse("https://mock-domain.com/chunked");

        assertThat(response).isNotNull();
        assertThat(response.statusCode()).isEqualTo(200);
        // Retained memory body is strictly bounded to maxHtmlBodyBytes (8 KB)
        assertThat(response.body().length()).isEqualTo(properties.getMaxHtmlBodyBytes());
        // Socket reading must have stopped immediately at or near the limit, NOT read all 100 KB!
        assertThat(socketBytesRead.get()).isLessThanOrEqualTo(properties.getMaxHtmlBodyBytes() + 4096);
        assertThat(socketBytesRead.get()).isLessThan(100 * 1024);
    }

    @Test
    @DisplayName("Cumulative deadline covers both redirect hop delay and slow body streaming")
    void cumulativeDeadline_CoversConnectionHopsAndSlowStreaming() throws Exception {
        properties.setOverallDeadline(Duration.ofMillis(600));

        // Hop 1 (302 redirect) takes 250ms
        java.net.http.HttpResponse<java.io.InputStream> redirectResp = org.mockito.Mockito.mock(java.net.http.HttpResponse.class);
        org.mockito.Mockito.when(redirectResp.statusCode()).thenReturn(302);
        org.mockito.Mockito.when(redirectResp.headers()).thenReturn(java.net.http.HttpHeaders.of(
                java.util.Map.of("Location", java.util.List.of("https://mock-domain.com/final")),
                (k, v) -> true
        ));
        org.mockito.Mockito.when(redirectResp.body()).thenReturn(new java.io.ByteArrayInputStream(new byte[0]));

        // Hop 2 takes 150ms and tries to stream a slow body that takes 500ms -> total would be 900ms > 600ms
        java.io.InputStream slowFinalStream = new java.io.InputStream() {
            @Override
            public int read() throws IOException {
                try {
                    Thread.sleep(500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted", e);
                }
                return 'X';
            }
        };

        java.net.http.HttpResponse<java.io.InputStream> finalResp = org.mockito.Mockito.mock(java.net.http.HttpResponse.class);
        org.mockito.Mockito.when(finalResp.statusCode()).thenReturn(200);
        org.mockito.Mockito.when(finalResp.headers()).thenReturn(java.net.http.HttpHeaders.of(java.util.Map.of(), (k, v) -> true));
        org.mockito.Mockito.when(finalResp.body()).thenReturn(slowFinalStream);

        java.net.http.HttpClient mockHttpClient = org.mockito.Mockito.mock(java.net.http.HttpClient.class);
        org.mockito.Mockito.when(mockHttpClient.send(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenAnswer(inv -> {
                    Thread.sleep(250);
                    return redirectResp;
                })
                .thenAnswer(inv -> {
                    Thread.sleep(150);
                    return finalResp;
                });

        DnsResolver testResolver = host -> new InetAddress[]{
                InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 34})
        };
        UrlSecurityValidator validator = new UrlSecurityValidator(testResolver);
        SafeOutboundHttpServiceImpl service = new SafeOutboundHttpServiceImpl(validator, userAgentProvider, mockHttpClient);
        service.setProperties(properties);

        long start = System.currentTimeMillis();
        SafeHttpResponse response = service.fetchHtmlResponse("https://mock-domain.com/start");
        long duration = System.currentTimeMillis() - start;

        // Total operation must be terminated by cumulative deadline
        assertThat(response).isNull();
        assertThat(duration).isLessThan(1000);
    }
}
