package com.arjun.hotdrop_backend.aspect;

import com.arjun.hotdrop_backend.annotation.RateLimited;
import com.arjun.hotdrop_backend.error.RateLimitExceededException;
import com.arjun.hotdrop_backend.error.RateLimiterUnavailableException;
import com.arjun.hotdrop_backend.service.RateLimiterService;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.Refill;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.net.InetAddress;
import java.time.Duration;
import java.util.regex.Pattern;

/**
 * Enforces {@link RateLimited} using Redis-backed Bucket4j with a bounded local fallback cache.
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class RateLimitAspect {

    private static final Pattern IPV4_PATTERN = Pattern.compile(
            "^(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$"
    );

    private static final Pattern IPV6_PATTERN = Pattern.compile(
            "^[0-9a-fA-F:]+$"
    );

    private final Cache<String, Bucket> localFallbackBuckets = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterAccess(Duration.ofMinutes(10))
            .build();

    private final RateLimiterService rateLimiterService;

    @Around("@annotation(rateLimited)")
    public Object enforceRateLimit(ProceedingJoinPoint joinPoint, RateLimited rateLimited) throws Throwable {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        String actionName = joinPoint.getSignature().getName();

        String rateLimitKey;
        if (attributes != null) {
            HttpServletRequest request = attributes.getRequest();
            rateLimitKey = resolveLimitKey(request, actionName);
        } else {
            log.warn("Rate-limited method '{}' called outside web context. Using user identity.", actionName);
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            String clientIdentifier = (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal()))
                    ? "USER:" + auth.getName()
                    : "NON_WEB";
            rateLimitKey = actionName + ":" + clientIdentifier;
        }

        int capacity = rateLimited.capacity();
        int refillTokens = rateLimited.refillTokens();
        int durationSeconds = rateLimited.refillDurationSeconds();

        log.debug("Checking rate limit for {} (limit: {} per {}s, key: {})",
                actionName, capacity, durationSeconds, rateLimitKey);

        boolean allowed;
        try {
            allowed = rateLimiterService.tryConsume(rateLimitKey, capacity, refillTokens, durationSeconds);
        } catch (RateLimiterUnavailableException ex) {
            if (!rateLimited.failOpen()) {
                throw ex;
            }
            log.warn("Redis rate limiter unavailable for {}; using local in-memory fallback bucket.", actionName);
            allowed = tryConsumeLocalFallback(rateLimitKey, capacity, refillTokens, durationSeconds);
        }

        if (!allowed) {
            log.warn("Too many requests for key: {}", rateLimitKey);
            throw new RateLimitExceededException("Rate limit exceeded. Please wait before trying again.");
        }

        return joinPoint.proceed();
    }

    private boolean tryConsumeLocalFallback(String key, int capacity, int refillTokens, int durationSeconds) {
        Bucket bucket = localFallbackBuckets.get(key, k -> Bucket.builder()
                .addLimit(Bandwidth.classic(
                        capacity,
                        Refill.greedy(refillTokens, Duration.ofSeconds(durationSeconds))
                ))
                .build());
        return bucket != null && bucket.tryConsume(1);
    }

    private String resolveLimitKey(HttpServletRequest request, String actionName) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        String clientIdentifier;
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
            clientIdentifier = "USER:" + auth.getName();
        } else {
            clientIdentifier = "IP:" + getClientIp(request);
        }

        return actionName + ":" + clientIdentifier;
    }

    /**
     * Extracts the client IP address safely.
     * Proxy headers (X-Forwarded-For, X-Real-IP) are only honored when the immediate peer
     * (remoteAddr) is a loopback or private proxy address, preventing header spoofing on direct connections.
     */
    public static String getClientIp(HttpServletRequest request) {
        if (request == null) {
            return "UNKNOWN";
        }

        String remoteAddr = normalizeLoopback(request.getRemoteAddr() != null ? request.getRemoteAddr().trim() : null);

        if (isTrustedProxy(remoteAddr)) {
            String xForwardedFor = request.getHeader("X-Forwarded-For");
            if (xForwardedFor != null && !xForwardedFor.isBlank()) {
                String[] parts = xForwardedFor.split(",");
                for (String part : parts) {
                    String trimmed = normalizeLoopback(part.trim());
                    if (isValidIpAddress(trimmed)) {
                        return trimmed;
                    }
                }
            }

            String xRealIp = request.getHeader("X-Real-IP");
            if (xRealIp != null && !xRealIp.isBlank()) {
                String trimmed = normalizeLoopback(xRealIp.trim());
                if (isValidIpAddress(trimmed)) {
                    return trimmed;
                }
            }
        }

        return (remoteAddr != null && !remoteAddr.isBlank()) ? remoteAddr : "UNKNOWN";
    }

    private static boolean isTrustedProxy(String ip) {
        if (ip == null || ip.isBlank() || !isValidIpAddress(ip)) {
            return false;
        }
        try {
            InetAddress addr = InetAddress.getByName(ip);
            if (addr.isLoopbackAddress() || addr.isSiteLocalAddress() || addr.isLinkLocalAddress()) {
                return true;
            }
            byte[] raw = addr.getAddress();
            // Carrier-grade NAT (100.64.0.0/10) commonly used by cloud reverse proxies (e.g. Render)
            return raw.length == 4 && (raw[0] & 0xFF) == 100 && (raw[1] & 0xC0) == 64;
        } catch (Exception e) {
            return false;
        }
    }

    private static String normalizeLoopback(String ip) {
        if (ip == null) {
            return null;
        }
        if ("0:0:0:0:0:0:0:1".equals(ip) || "::1".equals(ip)) {
            return "127.0.0.1";
        }
        return ip;
    }

    private static boolean isValidIpAddress(String ip) {
        if (ip == null || ip.isBlank() || ip.length() > 45) {
            return false;
        }
        return IPV4_PATTERN.matcher(ip).matches() || IPV6_PATTERN.matcher(ip).matches();
    }
}
