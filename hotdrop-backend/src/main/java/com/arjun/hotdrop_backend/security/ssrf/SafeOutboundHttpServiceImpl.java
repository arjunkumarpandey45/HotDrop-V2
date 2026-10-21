package com.arjun.hotdrop_backend.security.ssrf;

import com.arjun.hotdrop_backend.utils.UserAgentProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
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
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Service
public class SafeOutboundHttpServiceImpl implements SafeOutboundHttpService {

    private static final int MAX_REDIRECTS = 5;
    private static final int MAX_HTML_BODY_BYTES = 2 * 1024 * 1024; // 2 MB
    private static final int MAX_PROBE_BODY_BYTES = 100 * 1024;     // 100 KB
    private static final int MAX_DRAIN_BYTES = 8192;                // 8 KB bounded draining

    private static final Duration DEFAULT_REQUEST_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration DEFAULT_OVERALL_DEADLINE = Duration.ofSeconds(15);
    private static final Duration PROBE_REQUEST_TIMEOUT = Duration.ofMillis(1500);
    private static final Duration PROBE_OVERALL_DEADLINE = Duration.ofMillis(2500);

    // Watchdog executor to enforce cumulative operation deadlines during socket reads and response body streaming
    private static final ScheduledThreadPoolExecutor WATCHDOG_EXECUTOR = new ScheduledThreadPoolExecutor(
            2,
            r -> {
                Thread t = new Thread(r, "ssrf-deadline-watchdog");
                t.setDaemon(true);
                return t;
            }
    );
    static {
        WATCHDOG_EXECUTOR.setRemoveOnCancelPolicy(true);
    }

    private final UrlSecurityValidator urlSecurityValidator;
    private final UserAgentProvider userAgentProvider;
    private final HttpClient httpClient;

    private SafeOutboundHttpProperties properties;

    public SafeOutboundHttpServiceImpl(UrlSecurityValidator urlSecurityValidator,
                                      UserAgentProvider userAgentProvider,
                                      HttpClient httpClient) {
        this.urlSecurityValidator = Objects.requireNonNull(urlSecurityValidator, "UrlSecurityValidator must not be null");
        this.userAgentProvider = Objects.requireNonNull(userAgentProvider, "UserAgentProvider must not be null");
        this.httpClient = Objects.requireNonNull(httpClient, "HttpClient must not be null");
    }

    @Autowired(required = false)
    public void setProperties(SafeOutboundHttpProperties properties) {
        this.properties = properties;
    }

    @Override
    public LinkCheckResult checkLink(String url) {
        UrlValidationResult validation = urlSecurityValidator.validate(url);
        if (!validation.isValid()) {
            log.warn("Blocked link verification for invalid or prohibited URL: {}", validation.errorMessage());
            return LinkCheckResult.dead(0, null, validation.errorMessage());
        }

        Duration reqTimeout = (properties != null) ? properties.getRequestTimeout() : DEFAULT_REQUEST_TIMEOUT;
        Duration totalDeadline = (properties != null) ? properties.getOverallDeadline() : DEFAULT_OVERALL_DEADLINE;

        long startNanos = System.nanoTime();

        // 1. Try HEAD request first
        SafeHttpResponse headResp = executeWithRedirects(
                url,
                "HEAD",
                reqTimeout,
                totalDeadline,
                0
        );

        if (headResp != null && headResp.statusCode() >= 200 && headResp.statusCode() < 400) {
            return LinkCheckResult.live(false, headResp.statusCode(), headResp.finalUri());
        }

        // Calculate remaining deadline for GET fallback
        long elapsedNanos = System.nanoTime() - startNanos;
        long remainingNanos = totalDeadline.toNanos() - elapsedNanos;
        if (remainingNanos <= 0) {
            log.warn("SSRF protection: overall operation deadline exceeded during link verification for '{}'", url);
            int status = (headResp != null) ? headResp.statusCode() : 0;
            URI finalUri = (headResp != null) ? headResp.finalUri() : null;
            return LinkCheckResult.dead(status, finalUri, "Verification timed out");
        }

        Duration remainingDeadline = Duration.ofNanos(remainingNanos);
        Duration getHopTimeout = Duration.ofNanos(Math.min(reqTimeout.toNanos(), remainingNanos));

        // 2. If HEAD fails or returns non-2xx/3xx (e.g. 405 Method Not Allowed), fall back to GET
        SafeHttpResponse getResp = executeWithRedirects(
                url,
                "GET",
                getHopTimeout,
                remainingDeadline,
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

        Duration reqTimeout = (properties != null) ? properties.getRequestTimeout() : DEFAULT_REQUEST_TIMEOUT;
        Duration totalDeadline = (properties != null) ? properties.getOverallDeadline() : DEFAULT_OVERALL_DEADLINE;
        int maxBytes = (properties != null) ? properties.getMaxHtmlBodyBytes() : MAX_HTML_BODY_BYTES;

        return executeWithRedirects(url, "GET", reqTimeout, totalDeadline, maxBytes);
    }

    @Override
    public SafeHttpResponse fetchProbeResponse(String probeUrl) {
        UrlValidationResult validation = urlSecurityValidator.validate(probeUrl);
        if (!validation.isValid()) {
            log.warn("Blocked probe fetch for prohibited URL: {}", validation.errorMessage());
            return null;
        }

        Duration probeTimeout = (properties != null) ? properties.getProbeTimeout() : PROBE_REQUEST_TIMEOUT;
        Duration probeDeadline = (properties != null) ? properties.getProbeOverallDeadline() : PROBE_OVERALL_DEADLINE;
        int maxBytes = (properties != null) ? properties.getMaxProbeBodyBytes() : MAX_PROBE_BODY_BYTES;

        return executeWithRedirects(probeUrl, "GET", probeTimeout, probeDeadline, maxBytes);
    }

    @Override
    public boolean ping(String url) {
        UrlValidationResult validation = urlSecurityValidator.validate(url);
        if (!validation.isValid()) {
            log.warn("Blocked ping for prohibited URL: {}", validation.errorMessage());
            return false;
        }

        Duration reqTimeout = (properties != null) ? properties.getRequestTimeout() : DEFAULT_REQUEST_TIMEOUT;
        Duration totalDeadline = (properties != null) ? properties.getOverallDeadline() : DEFAULT_OVERALL_DEADLINE;

        SafeHttpResponse response = executeWithRedirects(url, "GET", reqTimeout, totalDeadline, 0);
        return response != null && response.statusCode() >= 200 && response.statusCode() < 400;
    }

    private SafeHttpResponse executeWithRedirects(String initialUrl,
                                                  String initialMethod,
                                                  Duration perHopTimeout,
                                                  Duration totalDeadline,
                                                  int maxBodyBytes) {
        String currentUrl = initialUrl;
        String currentMethod = initialMethod;
        Set<String> visitedUris = new HashSet<>();
        int redirectCount = 0;
        int maxRedirects = (properties != null) ? properties.getMaxRedirects() : MAX_REDIRECTS;

        long deadlineNanos = System.nanoTime() + totalDeadline.toNanos();

        while (redirectCount <= maxRedirects) {
            long remainingNanos = deadlineNanos - System.nanoTime();
            if (remainingNanos <= 0) {
                log.warn("SSRF protection: overall operation deadline ({}) exceeded for '{}'", totalDeadline, initialUrl);
                return null;
            }

            if (Thread.currentThread().isInterrupted()) {
                log.warn("SSRF protection: current thread interrupted during request to '{}'", currentUrl);
                return null;
            }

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

            Duration hopTimeout = Duration.ofNanos(Math.min(perHopTimeout.toNanos(), remainingNanos));
            String userAgent = userAgentProvider.getRandomUserAgent();
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(currentUri)
                    .timeout(hopTimeout)
                    .header("User-Agent", userAgent)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Cache-Control", "no-cache");

            if ("HEAD".equalsIgnoreCase(currentMethod)) {
                reqBuilder.method("HEAD", HttpRequest.BodyPublishers.noBody());
            } else {
                reqBuilder.GET();
            }

            HttpRequest request = reqBuilder.build();
            HttpResponse<InputStream> response;

            // Pin both request reference and host in execution context to defeat DNS rebinding across threads
            try (var ignored = ConnectionPinningContext.pin(request, validation.resolvedAddresses())) {
                response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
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
                    return readResponseBody(response, currentUri, maxBodyBytes, deadlineNanos);
                }

                redirectCount++;
                if (redirectCount > maxRedirects) {
                    log.warn("SSRF protection: maximum redirects ({}) exceeded for '{}'", maxRedirects, initialUrl);
                    drainAndClose(response, deadlineNanos);
                    return null;
                }

                String rawLocation = locationOpt.get().trim();
                URI nextUri;
                try {
                    nextUri = currentUri.resolve(rawLocation);
                } catch (Exception e) {
                    log.warn("Invalid redirect Location header '{}' from '{}'", rawLocation, currentUri);
                    drainAndClose(response, deadlineNanos);
                    return null;
                }

                drainAndClose(response, deadlineNanos);
                currentUrl = nextUri.toString();

                // For 301, 302, 303: switch subsequent request method to GET
                if (statusCode == 301 || statusCode == 302 || statusCode == 303) {
                    currentMethod = "GET";
                }
                continue;
            }

            return readResponseBody(response, currentUri, maxBodyBytes, deadlineNanos);
        }

        log.warn("SSRF protection: maximum redirects ({}) exceeded for '{}'", maxRedirects, initialUrl);
        return null;
    }

    private SafeHttpResponse readResponseBody(HttpResponse<InputStream> response,
                                              URI currentUri,
                                              int maxBodyBytes,
                                              long deadlineNanos) {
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
        long remainingNanos = deadlineNanos - System.nanoTime();
        if (remainingNanos <= 0) {
            log.warn("SSRF protection: cumulative operation deadline expired before reading response body from '{}'", currentUri);
            try {
                if (response.body() != null) {
                    response.body().close();
                }
            } catch (Exception ignored) {
            }
            return null;
        }

        Thread callerThread = Thread.currentThread();
        AtomicBoolean deadlineExceeded = new AtomicBoolean(false);
        ScheduledFuture<?> watchdogTask = WATCHDOG_EXECUTOR.schedule(() -> {
            deadlineExceeded.set(true);
            try {
                log.warn("SSRF protection: cumulative operation deadline expired while streaming body from '{}'", currentUri);
                if (response.body() != null) {
                    response.body().close();
                }
            } catch (Exception ignored) {
            }
            callerThread.interrupt();
        }, remainingNanos, TimeUnit.NANOSECONDS);

        // Difference between bytes read from socket and bytes retained in memory:
        // 1. totalBytesReadFromSocket: Cumulative raw bytes pulled from the network socket.
        //    Once this reaches maxBodyBytes, we terminate reading immediately and close the socket.
        //    The server cannot force the application to download more data than maxBodyBytes.
        // 2. bytesRetainedInMemory: String/ByteArray buffer bytes stored on the JVM heap.
        //    Capped strictly at maxBodyBytes, ensuring that memory usage is strictly bounded.
        try (InputStream is = response.body()) {
            if (is != null && maxBodyBytes > 0) {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int read;
                int totalBytesReadFromSocket = 0;
                int bytesRetainedInMemory = 0;

                while (!deadlineExceeded.get() && System.nanoTime() < deadlineNanos && (read = is.read(buffer)) != -1) {
                    totalBytesReadFromSocket += read;

                    // Enforce retention limit in memory buffer
                    if (bytesRetainedInMemory < maxBodyBytes) {
                        int toRetain = Math.min(read, maxBodyBytes - bytesRetainedInMemory);
                        baos.write(buffer, 0, toRetain);
                        bytesRetainedInMemory += toRetain;
                    }

                    // Stop reading immediately once the configured socket-read limit is reached
                    if (totalBytesReadFromSocket >= maxBodyBytes) {
                        log.debug("Response body streaming terminated: socket read {} bytes reached configured limit of {} bytes for '{}'",
                                totalBytesReadFromSocket, maxBodyBytes, currentUri);
                        break;
                    }

                    // Check cumulative deadline between chunk reads
                    if (System.nanoTime() >= deadlineNanos || deadlineExceeded.get()) {
                        log.warn("SSRF protection: cumulative deadline expired during response body streaming for '{}'", currentUri);
                        break;
                    }
                }
                body = baos.toString(StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            if (deadlineExceeded.get()) {
                log.warn("SSRF protection: response reading timed out against cumulative deadline for '{}'", currentUri);
            } else {
                log.warn("Error reading response body from '{}': {}", currentUri, e.getMessage());
            }
        } finally {
            watchdogTask.cancel(false);
            if (deadlineExceeded.get()) {
                Thread.interrupted();
            }
        }

        if (deadlineExceeded.get() || System.nanoTime() >= deadlineNanos) {
            log.warn("SSRF protection: cumulative operation deadline expired during response body reading for '{}'", currentUri);
            return null;
        }

        return new SafeHttpResponse(statusCode, headers, cookies, body, currentUri);
    }

    private void drainAndClose(HttpResponse<InputStream> response, long deadlineNanos) {
        if (response == null) {
            return;
        }
        int maxDrain = (properties != null) ? properties.getMaxDrainBytes() : MAX_DRAIN_BYTES;
        long remainingNanos = deadlineNanos - System.nanoTime();
        if (remainingNanos <= 0) {
            try {
                if (response.body() != null) {
                    response.body().close();
                }
            } catch (Exception ignored) {
            }
            return;
        }

        Thread callerThread = Thread.currentThread();
        AtomicBoolean deadlineExceeded = new AtomicBoolean(false);
        ScheduledFuture<?> watchdogTask = WATCHDOG_EXECUTOR.schedule(() -> {
            deadlineExceeded.set(true);
            try {
                if (response.body() != null) {
                    response.body().close();
                }
            } catch (Exception ignored) {
            }
            callerThread.interrupt();
        }, remainingNanos, TimeUnit.NANOSECONDS);

        try (InputStream is = response.body()) {
            if (is != null) {
                byte[] drainBuffer = new byte[1024];
                int totalDrained = 0;
                int read;
                while (totalDrained < maxDrain && System.nanoTime() < deadlineNanos && !deadlineExceeded.get()
                        && (read = is.read(drainBuffer, 0, Math.min(drainBuffer.length, maxDrain - totalDrained))) != -1) {
                    totalDrained += read;
                }
            }
        } catch (Exception ignored) {
        } finally {
            watchdogTask.cancel(false);
            if (deadlineExceeded.get()) {
                Thread.interrupted();
            }
        }
    }
}
