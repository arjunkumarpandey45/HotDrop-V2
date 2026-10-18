package com.arjun.hotdrop_backend.service;

import com.arjun.hotdrop_backend.error.RateLimiterUnavailableException;
import com.arjun.hotdrop_backend.service.impl.RateLimiterServiceImpl;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.distributed.BucketProxy;
import io.github.bucket4j.distributed.proxy.RemoteBucketBuilder;
import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RateLimiterServiceImplTest {

    @Mock
    private LettuceBasedProxyManager<byte[]> proxyManager;

    @Mock
    private RemoteBucketBuilder<byte[]> bucketBuilder;

    @Mock
    private BucketProxy bucketProxy;

    @InjectMocks
    private RateLimiterServiceImpl rateLimiterService;

    @Nested
    @DisplayName("Configuration Tests")
    class ConfigurationTests {

        @Test
        @DisplayName("getConfiguration should create valid BucketConfiguration with specified parameters")
        void getConfiguration_BuildsValidConfiguration() {
            Supplier<BucketConfiguration> configSupplier = rateLimiterService.getConfiguration(20, 10, 60);

            assertThat(configSupplier).isNotNull();
            BucketConfiguration config = configSupplier.get();
            assertThat(config).isNotNull();
            assertThat(config.getBandwidths()).hasSize(1);
            assertThat(config.getBandwidths()[0].getCapacity()).isEqualTo(20L);
        }
    }

    @Nested
    @DisplayName("tryConsume Tests")
    class TryConsumeTests {

        @Test
        @DisplayName("1. Redis available and request allowed -> returns true")
        void tryConsume_DefaultParameters_Allowed_ReturnsTrue() {
            when(proxyManager.builder()).thenReturn(bucketBuilder);
            when(bucketBuilder.build(any(byte[].class), any(Supplier.class))).thenReturn(bucketProxy);
            when(bucketProxy.tryConsume(1L)).thenReturn(true);

            boolean result = rateLimiterService.tryConsume("user_ip_127.0.0.1");

            assertThat(result).isTrue();
            verify(bucketProxy).tryConsume(1L);
        }

        @Test
        @DisplayName("2. Confirmed rate-limit rejection -> returns false (leads to HTTP 429)")
        void tryConsume_CustomParameters_LimitExceeded_ReturnsFalse() {
            when(proxyManager.builder()).thenReturn(bucketBuilder);
            when(bucketBuilder.build(any(byte[].class), any(Supplier.class))).thenReturn(bucketProxy);
            when(bucketProxy.tryConsume(1L)).thenReturn(false);

            boolean result = rateLimiterService.tryConsume("user_ip_127.0.0.1", 5, 5, 30);

            assertThat(result).isFalse();
            verify(bucketProxy).tryConsume(1L);
        }

        @Test
        @DisplayName("3. Redis connection failure -> throws RateLimiterUnavailableException (fail-closed)")
        void tryConsume_ConnectionFailure_ThrowsRateLimiterUnavailableException() {
            RuntimeException connectionEx = new RuntimeException("Connection refused: localhost/127.0.0.1:6379");
            when(proxyManager.builder()).thenThrow(connectionEx);

            assertThatThrownBy(() -> rateLimiterService.tryConsume("user_ip_127.0.0.1"))
                    .isInstanceOf(RateLimiterUnavailableException.class)
                    .hasMessageContaining("Rate limiter service is temporarily unavailable")
                    .hasCause(connectionEx);
        }

        @Test
        @DisplayName("4. Redis timeout -> throws RateLimiterUnavailableException with original cause preserved")
        void tryConsume_Timeout_ThrowsRateLimiterUnavailableException() {
            RuntimeException timeoutEx = new RuntimeException("Redis command timed out after 3000ms");
            when(proxyManager.builder()).thenReturn(bucketBuilder);
            when(bucketBuilder.build(any(byte[].class), any(Supplier.class))).thenReturn(bucketProxy);
            when(bucketProxy.tryConsume(1L)).thenThrow(timeoutEx);

            assertThatThrownBy(() -> rateLimiterService.tryConsume("user_ip_127.0.0.1", 10, 10, 60))
                    .isInstanceOf(RateLimiterUnavailableException.class)
                    .hasMessageContaining("Rate limiter service is temporarily unavailable")
                    .hasCause(timeoutEx);
        }

        @Test
        @DisplayName("5. Unexpected infrastructure exception -> throws RateLimiterUnavailableException")
        void tryConsume_UnexpectedException_ThrowsRateLimiterUnavailableException() {
            IllegalStateException unexpectedEx = new IllegalStateException("Internal bucket serialization error");
            when(proxyManager.builder()).thenThrow(unexpectedEx);

            assertThatThrownBy(() -> rateLimiterService.tryConsume("action_test_key"))
                    .isInstanceOf(RateLimiterUnavailableException.class)
                    .hasCause(unexpectedEx);
        }

        @Test
        @DisplayName("6 & 7. No failure is converted into an allowed decision (never fails open)")
        void tryConsume_NeverFailsOpenOnAnyException() {
            when(proxyManager.builder()).thenThrow(new RuntimeException("Fatal cluster error"));

            assertThatThrownBy(() -> rateLimiterService.tryConsume("critical_operation_key"))
                    .isInstanceOf(RateLimiterUnavailableException.class);
        }
    }
}
