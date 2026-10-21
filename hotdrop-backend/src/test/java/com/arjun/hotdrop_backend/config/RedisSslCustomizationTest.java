package com.arjun.hotdrop_backend.config;

import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import io.lettuce.core.AbstractRedisClient;
import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.async.RedisAsyncCommands;
import io.lettuce.core.codec.RedisCodec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RedisSslCustomizationTest {

    @Nested
    @ExtendWith(MockitoExtension.class)
    @DisplayName("Bucket4j Lettuce ProxyManager Tests")
    class Bucket4jProxyManagerTests {

        @Mock
        private LettuceConnectionFactory connectionFactory;

        @Mock
        private RedisClient redisClient;

        @Mock
        private StatefulRedisConnection<byte[], byte[]> statefulConnection;

        @Mock
        private RedisAsyncCommands<byte[], byte[]> asyncCommands;

        private final Bucket4jRedisConfig bucket4jRedisConfig = new Bucket4jRedisConfig();

        @Test
        @DisplayName("Should successfully create LettuceBasedProxyManager when native client is standalone RedisClient")
        void testProxyManager_StandaloneRedisClient_Success() {
            when(connectionFactory.getNativeClient()).thenReturn(redisClient);
            when(statefulConnection.async()).thenReturn(asyncCommands);
            when(redisClient.connect(any(RedisCodec.class))).thenReturn(statefulConnection);

            LettuceBasedProxyManager<byte[]> manager = bucket4jRedisConfig.proxyManager(connectionFactory);

            assertThat(manager).isNotNull();
        }

        @Test
        @DisplayName("Should throw IllegalStateException when native client is RedisClusterClient")
        void testProxyManager_ClusterClient_ThrowsIllegalStateException() {
            io.lettuce.core.cluster.RedisClusterClient clusterClient =
                    mock(io.lettuce.core.cluster.RedisClusterClient.class);
            when(connectionFactory.getNativeClient()).thenReturn(clusterClient);

            assertThatThrownBy(() -> bucket4jRedisConfig.proxyManager(connectionFactory))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("LettuceConnectionFactory must provide a standalone RedisClient for Bucket4j rate limiting");
        }

        @Test
        @DisplayName("Should throw IllegalStateException when native client is null")
        void testProxyManager_NullClient_ThrowsIllegalStateException() {
            when(connectionFactory.getNativeClient()).thenReturn(null);

            assertThatThrownBy(() -> bucket4jRedisConfig.proxyManager(connectionFactory))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("LettuceConnectionFactory must provide a standalone RedisClient for Bucket4j rate limiting");
        }

        @Test
        @DisplayName("Should throw IllegalStateException when native client is an unsupported AbstractRedisClient subclass")
        void testProxyManager_GenericAbstractRedisClient_ThrowsIllegalStateException() {
            AbstractRedisClient nonStandaloneClient = mock(AbstractRedisClient.class);
            when(connectionFactory.getNativeClient()).thenReturn(nonStandaloneClient);

            assertThatThrownBy(() -> bucket4jRedisConfig.proxyManager(connectionFactory))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("LettuceConnectionFactory must provide a standalone RedisClient for Bucket4j rate limiting");
        }
    }

    @Nested
    @DisplayName("Spring Boot Native Redis SSL Configuration Tests")
    class SpringBootRedisSslTests {

        private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(RedisAutoConfiguration.class));

        @Test
        @DisplayName("Spring Boot should enable SSL when spring.data.redis.url uses rediss:// scheme")
        void testSpringBootNativeSsl_RedissScheme_EnablesSsl() {
            contextRunner
                    .withPropertyValues("spring.data.redis.url=rediss://default:placeholder@test-redis.io:6379")
                    .run(context -> {
                        assertThat(context).hasSingleBean(LettuceConnectionFactory.class);
                        LettuceConnectionFactory factory = context.getBean(LettuceConnectionFactory.class);
                        assertThat(factory.isUseSsl()).isTrue();
                    });
        }

        @Test
        @DisplayName("Spring Boot should disable SSL when spring.data.redis.url uses redis:// and ssl.enabled=false")
        void testSpringBootNativeSsl_PlaintextScheme_DisablesSsl() {
            contextRunner
                    .withPropertyValues(
                            "spring.data.redis.url=redis://localhost:6379",
                            "spring.data.redis.ssl.enabled=false"
                    )
                    .run(context -> {
                        assertThat(context).hasSingleBean(LettuceConnectionFactory.class);
                        LettuceConnectionFactory factory = context.getBean(LettuceConnectionFactory.class);
                        assertThat(factory.isUseSsl()).isFalse();
                    });
        }

        @Test
        @DisplayName("Spring Boot should enable SSL when spring.data.redis.ssl.enabled=true even with redis:// URL")
        void testSpringBootNativeSsl_SslEnabledTrue_EnablesSsl() {
            contextRunner
                    .withPropertyValues(
                            "spring.data.redis.url=redis://localhost:6379",
                            "spring.data.redis.ssl.enabled=true"
                    )
                    .run(context -> {
                        assertThat(context).hasSingleBean(LettuceConnectionFactory.class);
                        LettuceConnectionFactory factory = context.getBean(LettuceConnectionFactory.class);
                        assertThat(factory.isUseSsl()).isTrue();
                    });
        }
    }
}
