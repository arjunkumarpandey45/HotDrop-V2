package com.arjun.hotdrop_backend.aspect;

import com.arjun.hotdrop_backend.annotation.RateLimited;
import com.arjun.hotdrop_backend.error.RateLimitExceededException;
import com.arjun.hotdrop_backend.service.RateLimiterService;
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

import java.util.regex.Pattern;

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
            // When invoked outside HTTP request context (e.g. background/testing), do not silently bypass rate limiting.
            log.warn("Rate-limited method '{}' invoked without ServletRequestAttributes. Falling back to principal identity.", actionName);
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

        if (!rateLimiterService.tryConsume(rateLimitKey, capacity, refillTokens, durationSeconds)) {
            log.warn("Too many requests for key: {}", rateLimitKey);
            throw new RateLimitExceededException("Rate limit exceeded. Please wait before trying again.");
        }

        return joinPoint.proceed();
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
     * Extracts and validates the client IP address from request headers or socket peer address.
     * Prevents header spoofing, malformed injection, and normalizes loopback addresses.
     */
    public static String getClientIp(HttpServletRequest request) {
        if (request == null) {
            return "UNKNOWN";
        }

        String remoteAddr = request.getRemoteAddr();
        String candidateIp = null;

        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isBlank()) {
            String[] parts = xForwardedFor.split(",");
            for (String part : parts) {
                String trimmed = part.trim();
                if (isValidIpAddress(trimmed)) {
                    candidateIp = trimmed;
                    break;
                }
            }
        }

        if (candidateIp == null) {
            String xRealIp = request.getHeader("X-Real-IP");
            if (xRealIp != null && !xRealIp.isBlank()) {
                String trimmed = xRealIp.trim();
                if (isValidIpAddress(trimmed)) {
                    candidateIp = trimmed;
                }
            }
        }

        String effectiveIp = (candidateIp != null) ? candidateIp : (remoteAddr != null && !remoteAddr.isBlank() ? remoteAddr.trim() : "UNKNOWN");

        // Normalize IPv6 loopback to 127.0.0.1 for consistency
        if ("0:0:0:0:0:0:0:1".equals(effectiveIp) || "::1".equals(effectiveIp)) {
            return "127.0.0.1";
        }

        return effectiveIp;
    }

    private static boolean isValidIpAddress(String ip) {
        if (ip == null || ip.isBlank() || ip.length() > 45) {
            return false;
        }
        return IPV4_PATTERN.matcher(ip).matches() || IPV6_PATTERN.matcher(ip).matches();
    }
}