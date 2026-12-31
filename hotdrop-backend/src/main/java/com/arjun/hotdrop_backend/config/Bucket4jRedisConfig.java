package com.arjun.hotdrop_backend.config;

import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import io.lettuce.core.RedisClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

import java.time.Duration;

/**
 * Configures Bucket4j's Redis proxy manager; requires a standalone Lettuce {@link RedisClient}.
 */
@Configuration
public class Bucket4jRedisConfig {

    @Bean
    public LettuceBasedProxyManager<byte[]> proxyManager(LettuceConnectionFactory connectionFactory) {
        Object nativeClient = connectionFactory.getNativeClient();
        if (!(nativeClient instanceof RedisClient redisClient)) {
            throw new IllegalStateException("LettuceConnectionFactory must provide a standalone RedisClient for Bucket4j rate limiting");
        }

        return LettuceBasedProxyManager.builderFor(redisClient)
                .withExpirationStrategy(
                        ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(Duration.ofMinutes(5))
                )
                .build();
    }
}