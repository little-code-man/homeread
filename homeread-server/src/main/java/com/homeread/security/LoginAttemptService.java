package com.homeread.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 基于 Caffeine 的轻量登录防爆破限流（单键 15 分钟内最多连续失败 5 次）。
 */
@Component
public class LoginAttemptService {

    private static final int MAX_ATTEMPTS = 5;

    private final Cache<String, AtomicInteger> attemptCache = Caffeine.newBuilder()
            .expireAfterWrite(15, TimeUnit.MINUTES)
            .maximumSize(1000)
            .build();

    public boolean isBlocked(String key) {
        AtomicInteger attempts = attemptCache.getIfPresent(key);
        return attempts != null && attempts.get() >= MAX_ATTEMPTS;
    }

    public void recordFailure(String key) {
        AtomicInteger attempts = attemptCache.get(key, k -> new AtomicInteger(0));
        attempts.incrementAndGet();
    }

    public void clear(String key) {
        attemptCache.invalidate(key);
    }
}
