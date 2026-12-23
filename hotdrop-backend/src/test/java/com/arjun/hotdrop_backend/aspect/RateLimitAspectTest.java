package com.arjun.hotdrop_backend.aspect;

import com.arjun.hotdrop_backend.annotation.RateLimited;
import com.arjun.hotdrop_backend.error.RateLimitExceededException;
import com.arjun.hotdrop_backend.error.RateLimiterUnavailableException;
import com.arjun.hotdrop_backend.service.RateLimiterService;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.Signature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RateLimitAspectTest {

    @Mock
    private RateLimiterService rateLimiterService;

    @Mock
    private ProceedingJoinPoint joinPoint;

    @Mock
    private Signature signature;

    @Mock
    private RateLimited rateLimited;

    @InjectMocks
    private RateLimitAspect rateLimitAspect;

    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        lenient().when(joinPoint.getSignature()).thenReturn(signature);
        lenient().when(signature.getName()).thenReturn("testEndpointAction");
        lenient().when(rateLimited.capacity()).thenReturn(10);
        lenient().when(rateLimited.refillTokens()).thenReturn(10);
        lenient().when(rateLimited.refillDurationSeconds()).thenReturn(60);
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Should proceed with target method invocation when rate limiter allows request")
    void enforceRateLimit_Allowed_ProceedsWithJoinPoint() throws Throwable {
        when(rateLimiterService.tryConsume(anyString(), anyInt(), anyInt(), anyInt())).thenReturn(true);
        when(joinPoint.proceed()).thenReturn("TargetMethodResult");

        Object result = rateLimitAspect.enforceRateLimit(joinPoint, rateLimited);

        assertThat(result).isEqualTo("TargetMethodResult");
        verify(joinPoint).proceed();
    }

    @Test
    @DisplayName("Should throw RateLimitExceededException and NOT proceed with target method when limit reached")
    void enforceRateLimit_LimitExceeded_ThrowsRateLimitExceededException_DoesNotProceed() throws Throwable {
        when(rateLimiterService.tryConsume(anyString(), anyInt(), anyInt(), anyInt())).thenReturn(false);

        assertThatThrownBy(() -> rateLimitAspect.enforceRateLimit(joinPoint, rateLimited))
                .isInstanceOf(RateLimitExceededException.class)
                .hasMessageContaining("Rate limit exceeded");

        verify(joinPoint, never()).proceed();
    }

    @Test
    @DisplayName("Should propagate RateLimiterUnavailableException and NOT proceed with target method when limiter fails")
    void enforceRateLimit_LimiterUnavailable_PropagatesException_DoesNotProceed() throws Throwable {
        RateLimiterUnavailableException redisError = new RateLimiterUnavailableException("Redis cluster unreachable");
        when(rateLimiterService.tryConsume(anyString(), anyInt(), anyInt(), anyInt())).thenThrow(redisError);

        assertThatThrownBy(() -> rateLimitAspect.enforceRateLimit(joinPoint, rateLimited))
                .isInstanceOf(RateLimiterUnavailableException.class)
                .hasMessage("Redis cluster unreachable");

        verify(joinPoint, never()).proceed();
    }

    @Test
    @DisplayName("Missing request attributes must NOT silently bypass rate limiting (uses non-web fallback)")
    void enforceRateLimit_MissingRequestAttributes_StillEnforcesRateLimit() throws Throwable {
        RequestContextHolder.resetRequestAttributes(); // Remove HTTP request attributes

        when(rateLimiterService.tryConsume(eq("testEndpointAction:NON_WEB"), eq(10), eq(10), eq(60)))
                .thenReturn(false);

        assertThatThrownBy(() -> rateLimitAspect.enforceRateLimit(joinPoint, rateLimited))
                .isInstanceOf(RateLimitExceededException.class);

        verify(joinPoint, never()).proceed();
    }

    @Test
    @DisplayName("Authenticated user identity should be used for rate limit key when available")
    void enforceRateLimit_AuthenticatedUser_UsesUsernameInKey() throws Throwable {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("john_doe", "pass", java.util.Collections.emptyList())
        );

        when(rateLimiterService.tryConsume(eq("testEndpointAction:USER:john_doe"), eq(10), eq(10), eq(60)))
                .thenReturn(true);
        when(joinPoint.proceed()).thenReturn("OK");

        Object result = rateLimitAspect.enforceRateLimit(joinPoint, rateLimited);

        assertThat(result).isEqualTo("OK");
        verify(rateLimiterService).tryConsume(eq("testEndpointAction:USER:john_doe"), eq(10), eq(10), eq(60));
    }

    @Test
    @DisplayName("Client IP extraction: Valid X-Forwarded-For single and multiple IPs")
    void getClientIp_ValidXForwardedFor() {
        request.addHeader("X-Forwarded-For", "203.0.113.195, 70.41.3.18, 150.172.238.178");
        assertThat(RateLimitAspect.getClientIp(request)).isEqualTo("203.0.113.195");
    }

    @Test
    @DisplayName("Client IP extraction: Malformed X-Forwarded-For should safely fall back to remoteAddr")
    void getClientIp_MalformedXForwardedFor_FallsBackToRemoteAddr() {
        request.setRemoteAddr("198.51.100.22");
        request.addHeader("X-Forwarded-For", "<script>alert(1)</script>, invalid-ip");

        assertThat(RateLimitAspect.getClientIp(request)).isEqualTo("198.51.100.22");
    }

    @Test
    @DisplayName("Client IP extraction: Valid X-Real-IP fallback when X-Forwarded-For missing")
    void getClientIp_XRealIpFallback() {
        request.setRemoteAddr("10.0.0.1");
        request.addHeader("X-Real-IP", "198.51.100.45");

        assertThat(RateLimitAspect.getClientIp(request)).isEqualTo("198.51.100.45");
    }

    @Test
    @DisplayName("Client IP extraction: Localhost IPv6 loopback should normalize to 127.0.0.1")
    void getClientIp_IPv6Loopback_Normalized() {
        request.setRemoteAddr("0:0:0:0:0:0:0:1");
        assertThat(RateLimitAspect.getClientIp(request)).isEqualTo("127.0.0.1");

        MockHttpServletRequest request2 = new MockHttpServletRequest();
        request2.setRemoteAddr("::1");
        assertThat(RateLimitAspect.getClientIp(request2)).isEqualTo("127.0.0.1");
    }

    @Test
    @DisplayName("Client IP extraction: Direct public remoteAddr must ignore spoofed X-Forwarded-For and X-Real-IP")
    void getClientIp_PublicRemoteAddr_IgnoresSpoofedHeaders() {
        request.setRemoteAddr("198.51.100.22");
        request.addHeader("X-Forwarded-For", "1.2.3.4");
        request.addHeader("X-Real-IP", "5.6.7.8");

        assertThat(RateLimitAspect.getClientIp(request)).isEqualTo("198.51.100.22");
    }

    @Test
    @DisplayName("failOpen=true falls back to local in-memory bucket when Redis is unavailable")
    void enforceRateLimit_FailOpenTrue_UsesLocalFallbackWhenRedisDown() throws Throwable {
        when(rateLimited.failOpen()).thenReturn(true);
        when(rateLimited.capacity()).thenReturn(2);
        when(rateLimited.refillTokens()).thenReturn(2);
        when(rateLimited.refillDurationSeconds()).thenReturn(60);
        when(rateLimiterService.tryConsume(anyString(), anyInt(), anyInt(), anyInt()))
                .thenThrow(new RateLimiterUnavailableException("Redis down"));
        when(joinPoint.proceed()).thenReturn("OK");

        assertThat(rateLimitAspect.enforceRateLimit(joinPoint, rateLimited)).isEqualTo("OK");
        assertThat(rateLimitAspect.enforceRateLimit(joinPoint, rateLimited)).isEqualTo("OK");
        assertThatThrownBy(() -> rateLimitAspect.enforceRateLimit(joinPoint, rateLimited))
                .isInstanceOf(RateLimitExceededException.class);
    }
}
