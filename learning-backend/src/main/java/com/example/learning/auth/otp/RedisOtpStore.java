package com.example.learning.auth.otp;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Redis 实现的 OTP 存储，具备本地内存回退逻辑，防止 Redis 短暂不可用导致验证码全失效。
 */
@Slf4j
@Component
@Profile("!test")
public class RedisOtpStore implements OtpStore {

    private static final String RATE_LIMIT_KEY = "otp:rate:";
    private static final String RATE_LIMIT_IP_KEY = "otp:rate-ip:";

    private final StringRedisTemplate redisTemplate;

    private final Map<String, Instant> fallbackRate = new ConcurrentHashMap<>();
    private final Map<String, Instant> fallbackRateIp = new ConcurrentHashMap<>();
    private final Map<String, OtpEntry> fallbackStore = new ConcurrentHashMap<>();

    private record OtpEntry(String code, Instant expireAt) {}

    public RedisOtpStore(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public boolean rateLimit(String receiver, int seconds) {
        try {
            String key = RATE_LIMIT_KEY + receiver;
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1) {
                redisTemplate.expire(key, Duration.ofSeconds(seconds));
                return false;
            }
            return true;
        } catch (DataAccessResourceFailureException ex) {
            log.warn("Redis 不可用，rateLimit fallback receiver={}", maskReceiver(receiver), ex);
            return fallbackRate(receiver, seconds, fallbackRate);
        }
    }

    @Override
    public boolean rateLimitIp(String clientIp, int seconds) {
        try {
            String key = RATE_LIMIT_IP_KEY + clientIp;
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1) {
                redisTemplate.expire(key, Duration.ofSeconds(seconds));
                return false;
            }
            return true;
        } catch (DataAccessResourceFailureException ex) {
            log.warn("Redis 不可用，rateLimitIp fallback ip={}", clientIp, ex);
            return fallbackRate(clientIp, seconds, fallbackRateIp);
        }
    }

    @Override
    public void save(String channel, String receiver, String code, Duration ttl) {
        String key = buildKey(channel, receiver);
        try {
            redisTemplate.opsForValue().set(key, code, ttl);
        } catch (DataAccessResourceFailureException ex) {
            log.warn("Redis 不可用，save fallback channel={} receiver={}", channel, maskReceiver(receiver), ex);
            fallbackStore.put(key, new OtpEntry(code, Instant.now().plus(ttl)));
        }
    }

    @Override
    public Optional<String> get(String channel, String receiver) {
        String key = buildKey(channel, receiver);
        try {
            return Optional.ofNullable(redisTemplate.opsForValue().get(key));
        } catch (DataAccessResourceFailureException ex) {
            OtpEntry entry = fallbackStore.get(key);
            if (entry == null || Instant.now().isAfter(entry.expireAt())) {
                fallbackStore.remove(key);
                return Optional.empty();
            }
            return Optional.of(entry.code());
        }
    }

    @Override
    public boolean consume(String channel, String receiver, String code) {
        String key = buildKey(channel, receiver);
        try {
            String cached = redisTemplate.opsForValue().get(key);
            if (code.equals(cached)) {
                redisTemplate.delete(key);
                return true;
            }
            return false;
        } catch (DataAccessResourceFailureException ex) {
            String keyLocal = buildKey(channel, receiver);
            OtpEntry entry = fallbackStore.get(keyLocal);
            if (entry != null && Instant.now().isBefore(entry.expireAt()) && code.equals(entry.code())) {
                fallbackStore.remove(keyLocal);
                return true;
            }
            return false;
        }
    }

    private boolean fallbackRate(String key, int seconds, Map<String, Instant> map) {
        Instant now = Instant.now();
        Instant last = map.get(key);
        if (last != null && now.isBefore(last.plusSeconds(seconds))) {
            return true;
        }
        map.put(key, now);
        return false;
    }

    private String buildKey(String channel, String receiver) {
        return "otp:" + channel + ":" + receiver;
    }

    private String maskReceiver(String receiver) {
        if (!StringUtils.hasText(receiver)) {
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
}
