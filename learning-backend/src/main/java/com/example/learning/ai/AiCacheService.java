package com.example.learning.ai;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

/**
 * AI 响应缓存服务。
 * 使用 Redis 缓存 AI 对话响应，减少重复调用，降低成本和延迟。
 */
@Slf4j
@Service
public class AiCacheService {

    private static final String CACHE_PREFIX = "ai:cache:";
    private static final String STATS_HIT_KEY = "ai:cache:stats:hit";
    private static final String STATS_MISS_KEY = "ai:cache:stats:miss";

    private final StringRedisTemplate redisTemplate;
    private final boolean cacheEnabled;
    private final Duration cacheTtl;
    private final int maxCacheSize;

    // 内存统计（补充 Redis 统计）
    private final AtomicLong localHitCount = new AtomicLong(0);
    private final AtomicLong localMissCount = new AtomicLong(0);

    @Autowired(required = false)
    public AiCacheService(
            StringRedisTemplate redisTemplate,
            @Value("${ai.cache.enabled:true}") boolean cacheEnabled,
            @Value("${ai.cache.ttl:1h}") Duration cacheTtl,
            @Value("${ai.cache.max-size:10000}") int maxCacheSize) {
        this.redisTemplate = redisTemplate;
        this.cacheEnabled = cacheEnabled && redisTemplate != null;
        this.cacheTtl = cacheTtl != null ? cacheTtl : Duration.ofHours(1);
        this.maxCacheSize = maxCacheSize;
        
        if (this.cacheEnabled) {
            log.info("[AI Cache] Enabled | TTL={} | maxSize={}", this.cacheTtl, this.maxCacheSize);
        } else {
            log.info("[AI Cache] Disabled or Redis unavailable");
        }
    }

    /**
     * 从缓存获取 AI 响应。
     * @param scene 场景标识（如 assistant, quiz, grade）
     * @param courseId 课程ID（可选）
     * @param userId 用户ID（可选，用于避免跨用户污染）
     * @param query 用户查询
     * @return 缓存的响应，未命中返回 null
     */
    public String get(String scene, Long courseId, Long userId, String query) {
        if (!cacheEnabled || !StringUtils.hasText(query)) {
            return null;
        }
        
        try {
            String key = buildCacheKey(scene, courseId, userId, query);
            String cached = redisTemplate.opsForValue().get(key);
            
            if (cached != null) {
                localHitCount.incrementAndGet();
                redisTemplate.opsForValue().increment(STATS_HIT_KEY);
                log.debug("[AI Cache] Hit | scene={} | course={} | keyPreview={}", 
                         scene, courseId, key.substring(0, Math.min(50, key.length())));
                return cached;
            } else {
                localMissCount.incrementAndGet();
                redisTemplate.opsForValue().increment(STATS_MISS_KEY);
                log.debug("[AI Cache] Miss | scene={} | course={}", scene, courseId);
                return null;
            }
        } catch (Exception ex) {
            log.warn("[AI Cache] Get error | scene={} | msg={}", scene, ex.getMessage());
            return null;
        }
    }

    public String get(String scene, Long courseId, String query) {
        return get(scene, courseId, null, query);
    }

    /**
     * 将 AI 响应存入缓存。
     * @param scene 场景标识
     * @param courseId 课程ID（可选）
     * @param userId 用户ID（可选，用于避免跨用户污染）
     * @param query 用户查询
     * @param response AI 响应
     */
    public void put(String scene, Long courseId, Long userId, String query, String response) {
        if (!cacheEnabled || !StringUtils.hasText(query) || !StringUtils.hasText(response)) {
            return;
        }
        
        try {
            String key = buildCacheKey(scene, courseId, userId, query);
            redisTemplate.opsForValue().set(key, response, cacheTtl);
            log.debug("[AI Cache] Put | scene={} | course={} | responseLen={}", 
                     scene, courseId, response.length());
        } catch (Exception ex) {
            log.warn("[AI Cache] Put error | scene={} | msg={}", scene, ex.getMessage());
        }
    }

    public void put(String scene, Long courseId, String query, String response) {
        put(scene, courseId, null, query, response);
    }

    /**
     * 使指定课程的缓存失效。
     * @param courseId 课程ID
     */
    public void invalidateByCourse(Long courseId) {
        if (!cacheEnabled || courseId == null) {
            return;
        }
        
        try {
            String pattern = CACHE_PREFIX + "*:c" + courseId + ":*";
            var keys = redisTemplate.keys(pattern);
            if (keys != null && !keys.isEmpty()) {
                redisTemplate.delete(keys);
                log.info("[AI Cache] Invalidated {} keys for course {}", keys.size(), courseId);
            }
        } catch (Exception ex) {
            log.warn("[AI Cache] Invalidate error | course={} | msg={}", courseId, ex.getMessage());
        }
    }

    /**
     * 清除所有 AI 缓存。
     */
    public void clearAll() {
        if (!cacheEnabled) {
            return;
        }
        
        try {
            var keys = redisTemplate.keys(CACHE_PREFIX + "*");
            if (keys != null && !keys.isEmpty()) {
                redisTemplate.delete(keys);
                log.info("[AI Cache] Cleared all {} keys", keys.size());
            }
            localHitCount.set(0);
            localMissCount.set(0);
        } catch (Exception ex) {
            log.warn("[AI Cache] Clear error | msg={}", ex.getMessage());
        }
    }

    /**
     * 获取缓存统计信息。
     */
    public CacheStats getStats() {
        long hit = localHitCount.get();
        long miss = localMissCount.get();
        long total = hit + miss;
        double hitRate = total > 0 ? (double) hit / total : 0.0;
        
        return new CacheStats(hit, miss, hitRate, cacheEnabled);
    }

    /**
     * 构建缓存键。
     * 格式: ai:cache:{scene}:c{courseId}:u{userId}:{queryHash}
     */
    private String buildCacheKey(String scene, Long courseId, Long userId, String query) {
        String normalizedQuery = normalizeQuery(query);
        String queryHash = md5Hash(normalizedQuery);
        String courseKey = courseId != null ? "c" + courseId : "c0";
        String userKey = userId != null ? "u" + userId : "u0";
        return CACHE_PREFIX + scene + ":" + courseKey + ":" + userKey + ":" + queryHash;
    }

    /**
     * 规范化查询：去除多余空白、转小写。
     */
    private String normalizeQuery(String query) {
        if (query == null) return "";
        return query.trim().toLowerCase().replaceAll("\\s+", " ");
    }

    /**
     * 计算 MD5 哈希。
     */
    private String md5Hash(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception ex) {
            // 降级：使用 hashCode
            return String.valueOf(input.hashCode());
        }
    }

    /**
     * 缓存统计信息。
     */
    public record CacheStats(long hitCount, long missCount, double hitRate, boolean enabled) {
    }
}
