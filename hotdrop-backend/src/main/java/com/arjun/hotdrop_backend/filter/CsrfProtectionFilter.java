package com.arjun.hotdrop_backend.filter;

import com.arjun.hotdrop_backend.config.CookieProperties;
import com.arjun.hotdrop_backend.error.ApiErrorResponseDto;
import com.arjun.hotdrop_backend.mapper.ErrorMapper;
import com.arjun.hotdrop_backend.utils.CookieUtils;
import com.arjun.hotdrop_backend.utils.TokenHashUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.common.lang.NonNull;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Cross-site compatible CSRF protection using double-submit token + strict Origin/Referer validation.
 * Exposes the token via both the XSRF-TOKEN cookie and the X-CSRF-Token response header
 * so cross-origin SPAs (e.g., Vercel -> Render) can obtain and attach X-XSRF-TOKEN.
 */
@Slf4j
@Component
public class CsrfProtectionFilter extends OncePerRequestFilter {

    public static final String CSRF_COOKIE_NAME = "XSRF-TOKEN";
    public static final String CSRF_HEADER_NAME = "X-XSRF-TOKEN";
    public static final String CSRF_RESPONSE_HEADER_NAME = "X-CSRF-Token";
    public static final String CSRF_TOKEN_ATTR = CsrfProtectionFilter.class.getName() + ".TOKEN";

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    private final CookieProperties cookieProperties;
    private final ErrorMapper errorMapper;
    private final ObjectMapper objectMapper;
    private final String frontendURL;

    public CsrfProtectionFilter(
            CookieProperties cookieProperties,
            ErrorMapper errorMapper,
            ObjectMapper objectMapper,
            @Value("${FRONTEND_URL:http://localhost:5173}") String frontendURL) {
        this.cookieProperties = cookieProperties != null ? cookieProperties : new CookieProperties();
        this.errorMapper = errorMapper;
        this.objectMapper = objectMapper;
        this.frontendURL = frontendURL != null ? frontendURL : "http://localhost:5173";
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {

        String method = request.getMethod() != null ? request.getMethod().toUpperCase() : "GET";

        if (SAFE_METHODS.contains(method)) {
            String existingCookie = CookieUtils.extractCookie(request, CSRF_COOKIE_NAME);
            String path = request.getRequestURI();
            if (existingCookie != null && !existingCookie.isBlank()) {
                request.setAttribute(CSRF_TOKEN_ATTR, existingCookie);
                response.setHeader(CSRF_RESPONSE_HEADER_NAME, existingCookie);
            } else if ("/auth/csrf".equals(path) || "/users/me".equals(path)) {
                String newToken = issueCsrfToken(request, response);
                request.setAttribute(CSRF_TOKEN_ATTR, newToken);
            }
            filterChain.doFilter(request, response);
            return;
        }

        if (!isTrustedOriginOrReferer(request)) {
            log.warn("Blocked state-changing request due to untrusted Origin/Referer at [{}]", request.getRequestURI());
            writeForbidden(response, request.getRequestURI(), "CSRF validation failed: untrusted origin.");
            return;
        }

        // Pure Bearer-token API clients without auth cookies are not vulnerable to browser cookie CSRF.
        boolean hasAuthCookies = hasAnyAuthCookie(request);
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        boolean isBearerOnlyClient = !hasAuthCookies && authHeader != null && authHeader.startsWith("Bearer ");

        if (!isBearerOnlyClient) {
            String cookieToken = CookieUtils.extractCookie(request, CSRF_COOKIE_NAME);
            String headerToken = request.getHeader(CSRF_HEADER_NAME);

            if (cookieToken == null || cookieToken.isBlank()
                    || headerToken == null || headerToken.isBlank()
                    || !constantTimeEquals(cookieToken, headerToken)) {
                log.warn("Blocked state-changing request due to missing or invalid CSRF token at [{}]", request.getRequestURI());
                writeForbidden(response, request.getRequestURI(), "CSRF token missing or invalid.");
                return;
            }
            request.setAttribute(CSRF_TOKEN_ATTR, cookieToken);
            response.setHeader(CSRF_RESPONSE_HEADER_NAME, cookieToken);
        }

        filterChain.doFilter(request, response);
    }

    public String issueCsrfToken(HttpServletRequest request, HttpServletResponse response) {
        String existing = CookieUtils.extractCookie(request, CSRF_COOKIE_NAME);
        String token = (existing != null && !existing.isBlank()) ? existing : TokenHashUtils.generateSecureToken();

        boolean secure = cookieProperties.isSecure() || (request != null && request.isSecure());
        ResponseCookie csrfCookie = ResponseCookie.from(CSRF_COOKIE_NAME, token)
                .httpOnly(false)
                .secure(secure)
                .path("/")
                .maxAge(7L * 24 * 60 * 60)
                .sameSite(cookieProperties.getSameSite())
                .build();

        response.addHeader(HttpHeaders.SET_COOKIE, csrfCookie.toString());
        response.setHeader(CSRF_RESPONSE_HEADER_NAME, token);
        return token;
    }

    private boolean hasAnyAuthCookie(HttpServletRequest request) {
        String access = CookieUtils.extractCookie(request, "accessToken");
        String refresh = CookieUtils.extractCookie(request, "refreshToken");
        return (access != null && !access.isBlank()) || (refresh != null && !refresh.isBlank());
    }

    private boolean isTrustedOriginOrReferer(HttpServletRequest request) {
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin != null) {
            if ("null".equalsIgnoreCase(origin.trim()) || origin.isBlank()) {
                return false;
            }
            return isAllowedOrigin(normalizeOrigin(origin), request);
        }

        String referer = request.getHeader(HttpHeaders.REFERER);
        if (referer != null && !referer.isBlank()) {
            String refererOrigin = extractOriginFromUrl(referer);
            return refererOrigin != null && isAllowedOrigin(refererOrigin, request);
        }

        // No Origin and no Referer (e.g. non-browser client or stripped referer):
        // Double-submit token validation still protects against browser CSRF.
        return true;
    }

    private boolean isAllowedOrigin(String candidateOrigin, HttpServletRequest request) {
        if (candidateOrigin == null) {
            return false;
        }
        List<String> allowedOrigins = getAllowedOrigins();
        if (allowedOrigins.stream().anyMatch(allowed -> allowed.equalsIgnoreCase(candidateOrigin))) {
            return true;
        }
        String serverOrigin = buildServerOrigin(request);
        return serverOrigin != null && serverOrigin.equalsIgnoreCase(candidateOrigin);
    }

    private List<String> getAllowedOrigins() {
        List<String> origins = Arrays.stream(frontendURL.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(this::normalizeOrigin)
                .toList();
        return origins.isEmpty() ? List.of("http://localhost:5173") : origins;
    }

    private String normalizeOrigin(String value) {
        String trimmed = value.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }

    private String extractOriginFromUrl(String url) {
        try {
            URI uri = URI.create(url.trim());
            if (uri.getScheme() == null || uri.getHost() == null) {
                return null;
            }
            int port = uri.getPort();
            return port > 0
                    ? uri.getScheme() + "://" + uri.getHost() + ":" + port
                    : uri.getScheme() + "://" + uri.getHost();
        } catch (Exception e) {
            return null;
        }
    }

    private String buildServerOrigin(HttpServletRequest request) {
        String scheme = request.getScheme();
        String host = request.getServerName();
        if (scheme == null || host == null) {
            return null;
        }
        int port = request.getServerPort();
        boolean isDefaultPort = ("http".equalsIgnoreCase(scheme) && port == 80)
                || ("https".equalsIgnoreCase(scheme) && port == 443)
                || port <= 0;
        return isDefaultPort ? scheme + "://" + host : scheme + "://" + host + ":" + port;
    }

    private boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8)
        );
    }

    private void writeForbidden(HttpServletResponse response, String path, String message) throws IOException {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());

        ApiErrorResponseDto dto = errorMapper != null
                ? errorMapper.toApiErrorResponseDto(
                        HttpStatus.FORBIDDEN.value(),
                        HttpStatus.FORBIDDEN.getReasonPhrase(),
                        message,
                        path,
                        MDC.get("requestId")
                )
                : ApiErrorResponseDto.builder()
                        .status(HttpStatus.FORBIDDEN.value())
                        .error(HttpStatus.FORBIDDEN.getReasonPhrase())
                        .message(message)
                        .path(path)
                        .build();

        ObjectMapper mapper = objectMapper != null ? objectMapper : new ObjectMapper();
        response.getWriter().write(mapper.writeValueAsString(dto));
    }
}
