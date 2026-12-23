package com.example.learning.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录限流服务：基于 Redis 对登录失败次数进行计数，
 * 防止暴力破解攻击。按 IP + 账号两个维度分别限制。
 */
@Slf4j
@Service
public class LoginRateLimiter {

    private static final String KEY_PREFIX = "login:fail:";
    /** 单个账号最大连续失败次数 */
    private static final int MAX_ATTEMPTS_PER_ACCOUNT = 5;
    /** 单个 IP 最大连续失败次数 */
    private static final int MAX_ATTEMPTS_PER_IP = 20;
    /** 锁定时长 */
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final StringRedisTemplate redisTemplate;
    private final Map<String, AttemptState> fallbackAttempts = new ConcurrentHashMap<>();

    public LoginRateLimiter(ObjectProvider<StringRedisTemplate> redisTemplateProvider) {
        this.redisTemplate = redisTemplateProvider.getIfAvailable();
    }

    /**
     * 检查账号或 IP 是否被锁定。
     *
     * @param account 登录账号
     * @param ip      客户端 IP
     * @return true 表示被锁定，应拒绝登录
     */
    public boolean isBlocked(String account, String ip) {
        return isKeyBlocked(accountKey(account), MAX_ATTEMPTS_PER_ACCOUNT)
            || isKeyBlocked(ipKey(ip), MAX_ATTEMPTS_PER_IP);
    }

    /**
     * 登录失败时递增失败计数。
     */
    public void recordFailure(String account, String ip) {
        incrementKey(accountKey(account));
        incrementKey(ipKey(ip));
        log.warn("[AUTH][RATE_LIMIT] 登录失败记录: account={}, ip={}", account, ip);
    }

    /**
     * 登录成功时清除失败计数。
     */
    public void clearFailures(String account, String ip) {
        if (redisTemplate != null) {
            try {
                redisTemplate.delete(accountKey(account));
                redisTemplate.delete(ipKey(ip));
            } catch (DataAccessException ex) {
                log.warn("[AUTH][RATE_LIMIT] Redis unavailable when clearing failures, using fallback", ex);
            }
        }
        fallbackAttempts.remove(accountKey(account));
        fallbackAttempts.remove(ipKey(ip));
    }

    /**
     * 获取账号剩余锁定时间（秒），未锁定返回 0。
     */
    public long getRemainingLockSeconds(String account) {
        if (redisTemplate != null) {
            try {
                Long ttl = redisTemplate.getExpire(accountKey(account));
                if (ttl == null || ttl <= 0) {
                    return 0;
                }
                String val = redisTemplate.opsForValue().get(accountKey(account));
                if (val != null && Integer.parseInt(val) >= MAX_ATTEMPTS_PER_ACCOUNT) {
                    return ttl;
                }
                return 0;
            } catch (DataAccessException ex) {
                log.warn("[AUTH][RATE_LIMIT] Redis unavailable when checking TTL, using fallback", ex);
            }
        }
        AttemptState state = getFallbackState(accountKey(account));
        if (state == null || state.count() < MAX_ATTEMPTS_PER_ACCOUNT) {
            return 0;
        }
        return Math.max(0, Duration.between(Instant.now(), state.expiresAt()).getSeconds());
    }

    private boolean isKeyBlocked(String key, int maxAttempts) {
        if (redisTemplate != null) {
            try {
                String val = redisTemplate.opsForValue().get(key);
                return val != null && Integer.parseInt(val) >= maxAttempts;
            } catch (DataAccessException ex) {
                log.warn("[AUTH][RATE_LIMIT] Redis unavailable when checking block state, using fallback", ex);
            }
        }
        AttemptState state = getFallbackState(key);
        return state != null && state.count() >= maxAttempts;
    }

    private void incrementKey(String key) {
        if (redisTemplate != null) {
            try {
                Long count = redisTemplate.opsForValue().increment(key);
                if (count != null && count == 1) {
                    redisTemplate.expire(key, LOCK_DURATION);
                }
                return;
            } catch (DataAccessException ex) {
                log.warn("[AUTH][RATE_LIMIT] Redis unavailable when recording failure, using fallback", ex);
            }
        }
        fallbackAttempts.compute(key, (ignored, existing) -> {
            Instant now = Instant.now();
            if (existing == null || now.isAfter(existing.expiresAt())) {
                return new AttemptState(1, now.plus(LOCK_DURATION));
            }
            return new AttemptState(existing.count() + 1, existing.expiresAt());
        });
    }

    private String accountKey(String account) {
        return KEY_PREFIX + "account:" + account;
    }

    private String ipKey(String ip) {
        return KEY_PREFIX + "ip:" + ip;
    }

    private AttemptState getFallbackState(String key) {
        AttemptState state = fallbackAttempts.get(key);
        if (state == null) {
            return null;
        }
        if (Instant.now().isAfter(state.expiresAt())) {
            fallbackAttempts.remove(key);
            return null;
        }
        return state;
    }

    private record AttemptState(int count, Instant expiresAt) {
    }
}
