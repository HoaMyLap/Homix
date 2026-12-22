package com.example.smartmanager.auth;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class TokenBlacklistService {

    private final StringRedisTemplate redisTemplate;
    private static final String BLACKLIST_PREFIX = "token:blacklist:";

    @Value("${app.security.blacklist-fail-closed:false}")
    private boolean failClosed;

    /**
     * Add token to Redis Blacklist with remaining expiration time
     */
    public void blacklistToken(String token, long expirationMs) {
        if (token == null || token.isEmpty()) return;
        if (expirationMs <= 0) return;
        try {
            String key = BLACKLIST_PREFIX + token;
            redisTemplate.opsForValue().set(key, "blacklisted", expirationMs, TimeUnit.MILLISECONDS);
            log.info("🚫 [Redis Blacklist] Token blacklisted successfully for {} ms", expirationMs);
        } catch (Exception e) {
            log.error("⚠️ [Redis Blacklist] Không thể ghi token vào Redis Blacklist: {}", e.getMessage());
        }
    }

    /**
     * Check if token is blacklisted
     */
    public boolean isBlacklisted(String token) {
        if (token == null || token.isEmpty()) return false;
        try {
            String key = BLACKLIST_PREFIX + token;
            Boolean hasKey = redisTemplate.hasKey(key);
            return Boolean.TRUE.equals(hasKey);
        } catch (Exception e) {
            log.error("⚠️ [Redis Blacklist] Không thể kiểm tra trạng thái token trên Redis: {}", e.getMessage());
            return failClosed;
        }
    }
}
