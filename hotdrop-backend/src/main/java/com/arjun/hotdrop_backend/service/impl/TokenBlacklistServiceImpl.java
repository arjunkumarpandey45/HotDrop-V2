package com.arjun.hotdrop_backend.service.impl;

import com.arjun.hotdrop_backend.service.TokenBlacklistService;
import com.arjun.hotdrop_backend.utils.TokenHashUtils;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

@RequiredArgsConstructor
@Slf4j
@Service
public class TokenBlacklistServiceImpl implements TokenBlacklistService {

    private final RedisTemplate<String, String> redisTemplate;
    private static final String BLACKLIST_PREFIX = "jwt:blacklist:";

    /**
     * Local bounded fallback store so tokens blacklisted on this node remain rejected
     * even if Redis is temporarily unavailable.
     */
    private final Cache<String, Instant> localFallbackBlacklist = Caffeine.newBuilder()
            .maximumSize(50_000)
            .expireAfterWrite(1, TimeUnit.HOURS)
            .build();

    @Override
    public void blacklistToken(String token, long remainingExpiryMillis) {
        if (token == null || token.isBlank() || remainingExpiryMillis <= 0) {
            return;
        }

        String tokenHash = TokenHashUtils.sha256Hex(token);
        localFallbackBlacklist.put(tokenHash, Instant.now().plusMillis(remainingExpiryMillis));

        try {
            String key = BLACKLIST_PREFIX + tokenHash;
            redisTemplate.opsForValue().set(key, "1", Duration.ofMillis(remainingExpiryMillis));
            log.info("Blacklisted token {} for {} ms", tokenHash.substring(0, 10) + "...", remainingExpiryMillis);
        } catch (Exception e) {
            log.error("Failed to blacklist token in Redis; retained in local fallback cache", e);
        }
    }

    @Override
    public boolean isTokenBlacklisted(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }

        String tokenHash = TokenHashUtils.sha256Hex(token);
        Instant localExpiry = localFallbackBlacklist.getIfPresent(tokenHash);
        if (localExpiry != null && localExpiry.isAfter(Instant.now())) {
            return true;
        }

        try {
            String key = BLACKLIST_PREFIX + tokenHash;
            return Boolean.TRUE.equals(redisTemplate.hasKey(key));
        } catch (Exception e) {
            log.error("Could not check if token is blacklisted in Redis. Falling back to local cache.", e);
            return false;
        }
    }
}
