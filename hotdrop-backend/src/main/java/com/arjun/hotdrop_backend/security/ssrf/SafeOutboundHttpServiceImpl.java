package com.arjun.hotdrop_backend.security.ssrf;

import com.arjun.hotdrop_backend.utils.UserAgentProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

@Slf4j
@Service
public class SafeOutboundHttpServiceImpl implements SafeOutboundHttpService {

    private static final int MAX_REDIRECTS = 5;
    private static final int MAX_HTML_BODY_BYTES = 2 * 1024 * 1024; // 2 MB
    private static final int MAX_PROBE_BODY_BYTES = 100 * 1024;     // 100 KB

    private static final Duration DEFAULT_REQUEST_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration PROBE_REQUEST_TIMEOUT = Duration.ofMillis(1500);

    private final UrlSecurityValidator urlSecurityValidator;
    private final UserAgentProvider userAgentProvider;
    private final HttpClient httpClient;

    public SafeOutboundHttpServiceImpl(UrlSecurityValidator urlSecurityValidator,
                                      UserAgentProvider userAgentProvider,
                                      HttpClient httpClient) {
        this.urlSecurityValidator = Objects.requireNonNull(urlSecurityValidator, "UrlSecurityValidator must not be null");
        this.userAgentProvider = Objects.requireNonNull(userAgentProvider, "UserAgentProvider must not be null");
        this.httpClient = Objects.requireNonNull(httpClient, "HttpClient must not be null");
    }

    @Override
    public LinkCheckResult checkLink(String url) {
        UrlValidationResult validation = urlSecurityValidator.validate(url);
        if (!validation.isValid()) {
            log.warn("Blocked link verification for invalid or prohibited URL: {}", validation.errorMessage());
            return LinkCheckResult.dead(0, null, validation.errorMessage());
        }

        // 1. Try HEAD request first
        SafeHttpResponse headResp = executeWithRedirects(
                url,
                "HEAD",
                DEFAULT_REQUEST_TIMEOUT,
                0
        );

        if (headResp != null && headResp.statusCode() >= 200 && headResp.statusCode() < 400) {
            return LinkCheckResult.live(false, headResp.statusCode(), headResp.finalUri());
        }

        // 2. If HEAD fails or returns non-2xx/3xx (e.g. 405 Method Not Allowed), fall back to GET
        SafeHttpResponse getResp = executeWithRedirects(
                url,
                "GET",
                DEFAULT_REQUEST_TIMEOUT,
                0
        );

        if (getResp != null && getResp.statusCode() >= 200 && getResp.statusCode() < 400) {
            return LinkCheckResult.live(true, getResp.statusCode(), getResp.finalUri());
        }

        int status = (getResp != null) ? getResp.statusCode() : (headResp != null ? headResp.statusCode() : 0);
        URI finalUri = (getResp != null) ? getResp.finalUri() : (headResp != null ? headResp.finalUri() : null);
        return LinkCheckResult.dead(status, finalUri, "Destination returned status " + status);
    }

    @Override
    public SafeHttpResponse fetchHtmlResponse(String url) {
        UrlValidationResult validation = urlSecurityValidator.validate(url);
        if (!validation.isValid()) {
            log.warn("Blocked HTML fetch for prohibited URL: {}", validation.errorMessage());
            return null;
        }

        return executeWithRedirects(url, "GET", DEFAULT_REQUEST_TIMEOUT, MAX_HTML_BODY_BYTES);
    }

    @Override
    public SafeHttpResponse fetchProbeResponse(String probeUrl) {
        UrlValidationResult validation = urlSecurityValidator.validate(probeUrl);
        if (!validation.isValid()) {
            log.warn("Blocked probe fetch for prohibited URL: {}", validation.errorMessage());
            return null;
        }

        return executeWithRedirects(probeUrl, "GET", PROBE_REQUEST_TIMEOUT, MAX_PROBE_BODY_BYTES);
    }

    @Override
    public boolean ping(String url) {
        UrlValidationResult validation = urlSecurityValidator.validate(url);
        if (!validation.isValid()) {
            log.warn("Blocked ping for prohibited URL: {}", validation.errorMessage());
            return false;
        }

        SafeHttpResponse response = executeWithRedirects(url, "GET", DEFAULT_REQUEST_TIMEOUT, 0);
        return response != null && response.statusCode() >= 200 && response.statusCode() < 400;
    }

    private SafeHttpResponse executeWithRedirects(String initialUrl,
                                                  String initialMethod,
                                                  Duration timeout,
                                                  int maxBodyBytes) {
        String currentUrl = initialUrl;
        String currentMethod = initialMethod;
        Set<String> visitedUris = new HashSet<>();
        int redirectCount = 0;

        while (redirectCount <= MAX_REDIRECTS) {
            // Validate URL at each hop before connecting
            UrlValidationResult validation = urlSecurityValidator.validate(currentUrl);
            if (!validation.isValid()) {
                log.warn("SSRF protection: blocked request to target '{}': {}", currentUrl, validation.errorMessage());
                return null;
            }

            URI currentUri = validation.safeUri();
            if (!visitedUris.add(currentUri.toString())) {
                log.warn("SSRF protection: redirect loop detected at URI '{}'", currentUri);
                return null;
            }

            String userAgent = userAgentProvider.getRandomUserAgent();
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(currentUri)
                    .timeout(timeout)
                    .header("User-Agent", userAgent)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Cache-Control", "no-cache");

            if ("HEAD".equalsIgnoreCase(currentMethod)) {
                reqBuilder.method("HEAD", HttpRequest.BodyPublishers.noBody());
            } else {
                reqBuilder.GET();
            }

            HttpResponse<InputStream> response;
            try {
                response = httpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofInputStream());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("Outbound HTTP request interrupted for '{}'", currentUri);
                return null;
            } catch (Exception e) {
                log.warn("Outbound HTTP request failed for '{}': {}", currentUri, e.getMessage());
                return null;
            }

            int statusCode = response.statusCode();

            // Handle manual redirect verification
            if (statusCode >= 300 && statusCode < 400) {
                Optional<String> locationOpt = response.headers().firstValue("Location");
                if (locationOpt.isEmpty() || locationOpt.get().isBlank()) {
                    return readResponseBody(response, currentUri, maxBodyBytes);
                }

                redirectCount++;
                if (redirectCount > MAX_REDIRECTS) {
                    log.warn("SSRF protection: maximum redirects exceeded for '{}'", initialUrl);
                    drainAndClose(response);
                    return null;
                }

                String rawLocation = locationOpt.get().trim();
                URI nextUri;
                try {
                    nextUri = currentUri.resolve(rawLocation);
                } catch (Exception e) {
                    log.warn("Invalid redirect Location header '{}' from '{}'", rawLocation, currentUri);
                    drainAndClose(response);
                    return null;
                }

                drainAndClose(response);
                currentUrl = nextUri.toString();

                // For 301, 302, 303: switch subsequent request method to GET
                if (statusCode == 301 || statusCode == 302 || statusCode == 303) {
                    currentMethod = "GET";
                }
                continue;
            }

            return readResponseBody(response, currentUri, maxBodyBytes);
        }

        log.warn("SSRF protection: maximum redirects ({}) exceeded for '{}'", MAX_REDIRECTS, initialUrl);
        return null;
    }

    private SafeHttpResponse readResponseBody(HttpResponse<InputStream> response, URI currentUri, int maxBodyBytes) {
        int statusCode = response.statusCode();

        Map<String, String> headers = new HashMap<>();
        response.headers().map().forEach((key, values) -> {
            if (key != null && values != null && !values.isEmpty()) {
                headers.put(key.toLowerCase(Locale.ROOT), String.join(",", values).toLowerCase(Locale.ROOT));
            }
        });

        Map<String, String> cookies = new HashMap<>();
        List<String> setCookieHeaders = response.headers().allValues("Set-Cookie");
        for (String cookie : setCookieHeaders) {
            if (cookie != null && !cookie.isBlank()) {
                String[] parts = cookie.split(";", 2);
                String[] kv = parts[0].split("=", 2);
                if (kv.length == 2) {
                    cookies.put(kv[0].trim().toLowerCase(Locale.ROOT), kv[1].trim());
                }
            }
        }

        String body = "";
        try (InputStream is = response.body()) {
            if (is != null && maxBodyBytes > 0) {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int read;
                int total = 0;
                while ((read = is.read(buffer)) != -1) {
                    baos.write(buffer, 0, read);
                    total += read;
                    if (total >= maxBodyBytes) {
                        break;
                    }
                }
                body = baos.toString(StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            log.warn("Error reading response body from '{}': {}", currentUri, e.getMessage());
        }

        return new SafeHttpResponse(statusCode, headers, cookies, body, currentUri);
    }

    private void drainAndClose(HttpResponse<InputStream> response) {
        try (InputStream is = response.body()) {
            if (is != null) {
                is.transferTo(java.io.OutputStream.nullOutputStream());
            }
        } catch (Exception ignored) {
        }
    }
}
