package com.arjun.hotdrop_backend.security.ssrf;

import com.arjun.hotdrop_backend.utils.UserAgentProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SafeOutboundHttpServiceTest {

    @Mock
    private UserAgentProvider userAgentProvider;

    @Mock
    private HttpClient httpClient;

    private UrlSecurityValidator validator;
    private SafeOutboundHttpServiceImpl safeHttpService;

    @BeforeEach
    void setUp() {
        lenient().when(userAgentProvider.getRandomUserAgent()).thenReturn("Mozilla/5.0 Test");

        // Use real UrlSecurityValidator with mock DNS mapping public-service.com to public IP 93.184.216.34
        DnsResolver mockDns = host -> {
            if ("public-service.com".equalsIgnoreCase(host) || "cdn.public-service.com".equalsIgnoreCase(host)) {
                return new java.net.InetAddress[]{
                        java.net.InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 34})
                };
            }
            throw new java.net.UnknownHostException("Mock DNS cannot resolve " + host);
        };

        validator = new UrlSecurityValidator(mockDns);
        safeHttpService = new SafeOutboundHttpServiceImpl(validator, userAgentProvider, httpClient);
    }

    @SuppressWarnings("unchecked")
    private HttpResponse<InputStream> createMockResponse(int statusCode, Map<String, List<String>> headers, String body) {
        HttpResponse<InputStream> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(statusCode);
        HttpHeaders httpHeaders = HttpHeaders.of(headers, (k, v) -> true);
        when(response.headers()).thenReturn(httpHeaders);
        lenient().when(response.body()).thenReturn(new ByteArrayInputStream(body.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        return response;
    }

    @Nested
    @DisplayName("Category C: Redirect Attacks Prevention")
    class RedirectAttackTests {

        @Test
        @DisplayName("Public URL redirecting to localhost must be blocked at redirect hop")
        void fetchHtml_RedirectToLocalhost_Blocked() throws Exception {
            HttpResponse<InputStream> redirectResponse = createMockResponse(
                    302,
                    Map.of("Location", List.of("http://localhost:8080/internal/admin")),
                    ""
            );
            doReturn(redirectResponse).when(httpClient).send(any(), any());

            SafeHttpResponse response = safeHttpService.fetchHtmlResponse("https://public-service.com/redirect");

            assertThat(response).isNull();
            // Verify httpClient was NEVER asked to connect to localhost
            verify(httpClient, never()).send(
                    argThat(req -> req.uri().toString().contains("localhost")),
                    any()
            );
        }

        @Test
        @DisplayName("Public URL redirecting to private IPv4 (192.168.1.1) must be blocked")
        void fetchHtml_RedirectToPrivateIp_Blocked() throws Exception {
            HttpResponse<InputStream> redirectResponse = createMockResponse(
                    301,
                    Map.of("Location", List.of("http://192.168.1.1/admin")),
                    ""
            );
            doReturn(redirectResponse).when(httpClient).send(any(), any());

            SafeHttpResponse response = safeHttpService.fetchHtmlResponse("https://public-service.com/login");

            assertThat(response).isNull();
            verify(httpClient, never()).send(
                    argThat(req -> req.uri().toString().contains("192.168.1.1")),
                    any()
            );
        }

        @Test
        @DisplayName("Public URL redirecting to AWS cloud metadata (169.254.169.254) must be blocked")
        void fetchHtml_RedirectToCloudMetadata_Blocked() throws Exception {
            HttpResponse<InputStream> redirectResponse = createMockResponse(
                    302,
                    Map.of("Location", List.of("http://169.254.169.254/latest/meta-data/iam/security-credentials/")),
                    ""
            );
            doReturn(redirectResponse).when(httpClient).send(any(), any());

            SafeHttpResponse response = safeHttpService.fetchHtmlResponse("https://public-service.com/meta");

            assertThat(response).isNull();
            verify(httpClient, never()).send(
                    argThat(req -> req.uri().toString().contains("169.254.169.254")),
                    any()
            );
        }

        @Test
        @DisplayName("Public URL redirecting to IPv6 loopback [::1] must be blocked")
        void fetchHtml_RedirectToIpv6Loopback_Blocked() throws Exception {
            HttpResponse<InputStream> redirectResponse = createMockResponse(
                    307,
                    Map.of("Location", List.of("http://[::1]:9000/console")),
                    ""
            );
            doReturn(redirectResponse).when(httpClient).send(any(), any());

            SafeHttpResponse response = safeHttpService.fetchHtmlResponse("https://public-service.com/ipv6");

            assertThat(response).isNull();
            verify(httpClient, never()).send(
                    argThat(req -> req.uri().toString().contains("::1")),
                    any()
            );
        }

        @Test
        @DisplayName("Public URL redirecting to unsupported scheme (file:///etc/passwd) must be blocked")
        void fetchHtml_RedirectToUnsupportedScheme_Blocked() throws Exception {
            HttpResponse<InputStream> redirectResponse = createMockResponse(
                    302,
                    Map.of("Location", List.of("file:///etc/passwd")),
                    ""
            );
            doReturn(redirectResponse).when(httpClient).send(any(), any());

            SafeHttpResponse response = safeHttpService.fetchHtmlResponse("https://public-service.com/file");

            assertThat(response).isNull();
            verify(httpClient, never()).send(
                    argThat(req -> "file".equalsIgnoreCase(req.uri().getScheme())),
                    any()
            );
        }

        @Test
        @DisplayName("Redirect loop must be detected and aborted")
        void fetchHtml_RedirectLoop_DetectedAndAborted() throws Exception {
            HttpResponse<InputStream> redirectResponse = createMockResponse(
                    302,
                    Map.of("Location", List.of("https://public-service.com/loop")),
                    ""
            );
            doReturn(redirectResponse).when(httpClient).send(any(), any());

            SafeHttpResponse response = safeHttpService.fetchHtmlResponse("https://public-service.com/loop");

            assertThat(response).isNull();
            // Should be called only once and detected loop
            verify(httpClient, times(1)).send(any(HttpRequest.class), any());
        }

        @Test
        @DisplayName("Redirect chain exceeding MAX_REDIRECTS (5) must be terminated")
        void fetchHtml_ExcessiveRedirects_Aborted() throws Exception {
            HttpResponse<InputStream> redirect1 = createMockResponse(302, Map.of("Location", List.of("https://public-service.com/r1")), "");
            HttpResponse<InputStream> redirect2 = createMockResponse(302, Map.of("Location", List.of("https://public-service.com/r2")), "");
            HttpResponse<InputStream> redirect3 = createMockResponse(302, Map.of("Location", List.of("https://public-service.com/r3")), "");
            HttpResponse<InputStream> redirect4 = createMockResponse(302, Map.of("Location", List.of("https://public-service.com/r4")), "");
            HttpResponse<InputStream> redirect5 = createMockResponse(302, Map.of("Location", List.of("https://public-service.com/r5")), "");
            HttpResponse<InputStream> redirect6 = createMockResponse(302, Map.of("Location", List.of("https://public-service.com/r6")), "");

            doReturn(redirect1, redirect2, redirect3, redirect4, redirect5, redirect6)
                    .when(httpClient).send(any(), any());

            SafeHttpResponse response = safeHttpService.fetchHtmlResponse("https://public-service.com/start");

            assertThat(response).isNull();
        }

        @Test
        @DisplayName("Valid relative redirect to safe destination should succeed")
        void fetchHtml_ValidRelativeRedirect_Succeeds() throws Exception {
            HttpResponse<InputStream> redirectResponse = createMockResponse(
                    302,
                    Map.of("Location", List.of("/app/dashboard")),
                    ""
            );
            HttpResponse<InputStream> finalResponse = createMockResponse(
                    200,
                    Map.of("Content-Type", List.of("text/html")),
                    "<html><body>Dashboard</body></html>"
            );

            doReturn(redirectResponse, finalResponse).when(httpClient).send(any(), any());

            SafeHttpResponse response = safeHttpService.fetchHtmlResponse("https://public-service.com/login");

            assertThat(response).isNotNull();
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).contains("Dashboard");
            assertThat(response.finalUri()).isEqualTo(URI.create("https://public-service.com/app/dashboard"));
        }
    }

    @Nested
    @DisplayName("checkLink and ping behavior")
    class CheckLinkAndPingTests {

        @Test
        @DisplayName("checkLink should return live when HEAD returns 200")
        void checkLink_Head200_Live() throws Exception {
            HttpResponse<InputStream> headResponse = createMockResponse(200, Map.of(), "");
            doReturn(headResponse).when(httpClient).send(argThat(req -> "HEAD".equals(req.method())), any());

            LinkCheckResult result = safeHttpService.checkLink("https://public-service.com");

            assertThat(result.isLive()).isTrue();
            assertThat(result.verifiedViaGet()).isFalse();
            assertThat(result.statusCode()).isEqualTo(200);
        }

        @Test
        @DisplayName("checkLink should fall back to GET when HEAD returns 405 Method Not Allowed")
        void checkLink_Head405_FallsBackToGet() throws Exception {
            HttpResponse<InputStream> headResponse = createMockResponse(405, Map.of(), "");
            HttpResponse<InputStream> getResponse = createMockResponse(200, Map.of(), "<html>OK</html>");

            doReturn(headResponse).when(httpClient).send(argThat(req -> "HEAD".equals(req.method())), any());
            doReturn(getResponse).when(httpClient).send(argThat(req -> "GET".equals(req.method())), any());

            LinkCheckResult result = safeHttpService.checkLink("https://public-service.com");

            assertThat(result.isLive()).isTrue();
            assertThat(result.verifiedViaGet()).isTrue();
            assertThat(result.statusCode()).isEqualTo(200);
        }

        @Test
        @DisplayName("checkLink should immediately reject prohibited destination without issuing HEAD or GET")
        void checkLink_ProhibitedUrl_RejectsWithoutNetwork() throws Exception {
            LinkCheckResult result = safeHttpService.checkLink("http://127.0.0.1:8080");

            assertThat(result.isLive()).isFalse();
            assertThat(result.failureReason()).contains("prohibited");
            verifyNoInteractions(httpClient);
        }

        @Test
        @DisplayName("ping should return false for prohibited URL without issuing HTTP call")
        void ping_ProhibitedUrl_ReturnsFalseWithoutNetwork() {
            boolean live = safeHttpService.ping("http://10.0.0.1");

            assertThat(live).isFalse();
            verifyNoInteractions(httpClient);
        }
    }
}
