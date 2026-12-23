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
 * OTP验证限流服务：防止OTP验证的暴力破解攻击。
 * 按账户（receiver）+ IP 两个维度分别限制验证失败次数。
 *
 * SECURITY-07: 强化OTP速率限制
 * - 账户级别：5次失败后锁定15分钟
 * - IP级别：强制启用，20次失败后锁定15分钟
 */
@Slf4j
@Service
public class OtpRateLimiter {

    private static final String KEY_PREFIX = "otp:verify:fail:";
    /** 单个账户（receiver）最大连续失败次数 */
    private static final int MAX_ATTEMPTS_PER_RECEIVER = 5;
    /** 单个 IP 最大连续失败次数 */
    private static final int MAX_ATTEMPTS_PER_IP = 20;
    /** 锁定时长 */
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final StringRedisTemplate redisTemplate;
    private final Map<String, AttemptState> fallbackAttempts = new ConcurrentHashMap<>();

    public OtpRateLimiter(ObjectProvider<StringRedisTemplate> redisTemplateProvider) {
        this.redisTemplate = redisTemplateProvider.getIfAvailable();
    }

    /**
     * 检查账户或 IP 是否被锁定。
     *
     * @param receiver 接收者（手机号或邮箱）
     * @param ip       客户端 IP
     * @return true 表示被锁定，应拒绝验证
     */
    public boolean isBlocked(String receiver, String ip) {
        return isKeyBlocked(receiverKey(receiver), MAX_ATTEMPTS_PER_RECEIVER)
            || isKeyBlocked(ipKey(ip), MAX_ATTEMPTS_PER_IP);
    }

    /**
     * OTP验证失败时递增失败计数。
     */
    public void recordFailure(String receiver, String ip) {
        incrementKey(receiverKey(receiver));
        incrementKey(ipKey(ip));
        log.warn("[SECURITY][OTP_RATE_LIMIT] OTP验证失败记录: receiver={}, ip={}", maskReceiver(receiver), maskIp(ip));
    }

    /**
     * OTP验证成功时清除失败计数。
     */
    public void clearFailures(String receiver, String ip) {
        if (redisTemplate != null) {
            try {
                redisTemplate.delete(receiverKey(receiver));
                redisTemplate.delete(ipKey(ip));
            } catch (DataAccessException ex) {
                log.warn("[SECURITY][OTP_RATE_LIMIT] Redis unavailable when clearing failures, using fallback", ex);
            }
        }
        fallbackAttempts.remove(receiverKey(receiver));
        fallbackAttempts.remove(ipKey(ip));
    }

    /**
     * 获取账户剩余锁定时间（秒），未锁定返回 0。
     */
    public long getRemainingLockSeconds(String receiver) {
        if (redisTemplate != null) {
            try {
                Long ttl = redisTemplate.getExpire(receiverKey(receiver));
                if (ttl == null || ttl <= 0) {
                    return 0;
                }
                String val = redisTemplate.opsForValue().get(receiverKey(receiver));
                if (val != null && Integer.parseInt(val) >= MAX_ATTEMPTS_PER_RECEIVER) {
                    return ttl;
                }
                return 0;
            } catch (DataAccessException ex) {
                log.warn("[SECURITY][OTP_RATE_LIMIT] Redis unavailable when checking TTL, using fallback", ex);
            }
        }
        AttemptState state = getFallbackState(receiverKey(receiver));
        if (state == null || state.count() < MAX_ATTEMPTS_PER_RECEIVER) {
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
                log.warn("[SECURITY][OTP_RATE_LIMIT] Redis unavailable when checking block state, using fallback", ex);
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
                log.warn("[SECURITY][OTP_RATE_LIMIT] Redis unavailable when recording failure, using fallback", ex);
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

    private String receiverKey(String receiver) {
        return KEY_PREFIX + "receiver:" + receiver;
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

    private String maskReceiver(String receiver) {
        if (receiver == null || receiver.isEmpty()) {
            return "unknown";
        }
        if (receiver.contains("@")) {
            String[] parts = receiver.split("@", 2);
            String name = parts[0];
            String masked = name.length() <= 2 ? name.charAt(0) + "***" : name.substring(0, 2) + "***";
            return masked + "@" + parts[1];
        }
        if (receiver.length() > 4) {
            return receiver.substring(0, 3) + "***" + receiver.substring(receiver.length() - 2);
        }
        return "***" + receiver.charAt(receiver.length() - 1);
    }

    private String maskIp(String ip) {
        if (ip == null || ip.isEmpty() || "0:0:0:0:0:0:0:1".equals(ip)) {
            return "local";
        }
        int lastDot = ip.lastIndexOf('.');
        if (lastDot > 0) {
            return ip.substring(0, lastDot) + ".x";
        }
        return ip;
    }

    private record AttemptState(int count, Instant expiresAt) {
    }
}
