package com.example.learning.ai;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * AI 调用指标服务。
 * 记录 AI 调用次数、token 使用量、响应时间等关键指标。
 */
@Slf4j
@Service
public class AiMetricsService {

    private static final String METRICS_PREFIX = "ai:metrics:";
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final StringRedisTemplate redisTemplate;
    private final boolean metricsEnabled;

    // 内存计数器（Redis 不可用时的降级方案）
    private final AtomicLong totalCalls = new AtomicLong(0);
    private final AtomicLong totalTokens = new AtomicLong(0);
    private final AtomicLong totalErrors = new AtomicLong(0);
    private final AtomicLong totalLatencyMs = new AtomicLong(0);

    @Autowired(required = false)
    public AiMetricsService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.metricsEnabled = redisTemplate != null;
        if (metricsEnabled) {
            log.info("[AI Metrics] Service initialized with Redis backend");
        } else {
            log.info("[AI Metrics] Service initialized with in-memory backend");
        }
    }

    /**
     * 记录一次 AI 调用。
     * @param scene 场景标识 (assistant, quiz, grade, rerank等)
     * @param inputTokens 输入 token 数
     * @param outputTokens 输出 token 数
     * @param latencyMs 响应时间(毫秒)
     * @param success 是否成功
     */
    public void recordCall(String scene, int inputTokens, int outputTokens, long latencyMs, boolean success) {
        String date = LocalDate.now().format(DATE_FMT);
        int totalTokensUsed = inputTokens + outputTokens;

        // 更新内存计数
        totalCalls.incrementAndGet();
        totalTokens.addAndGet(totalTokensUsed);
        totalLatencyMs.addAndGet(latencyMs);
        if (!success) {
            totalErrors.incrementAndGet();
        }

        // 更新 Redis 持久化指标
        if (metricsEnabled) {
            try {
                String dayKey = METRICS_PREFIX + "daily:" + date;
                String sceneKey = METRICS_PREFIX + "scene:" + scene + ":" + date;

                // 日级别统计
                redisTemplate.opsForHash().increment(dayKey, "calls", 1);
                redisTemplate.opsForHash().increment(dayKey, "inputTokens", inputTokens);
                redisTemplate.opsForHash().increment(dayKey, "outputTokens", outputTokens);
                redisTemplate.opsForHash().increment(dayKey, "totalTokens", totalTokensUsed);
                redisTemplate.opsForHash().increment(dayKey, "latencyMs", latencyMs);
                if (!success) {
                    redisTemplate.opsForHash().increment(dayKey, "errors", 1);
                }
                redisTemplate.expire(dayKey, Duration.ofDays(90)); // 保留90天

                // 场景级别统计
                redisTemplate.opsForHash().increment(sceneKey, "calls", 1);
                redisTemplate.opsForHash().increment(sceneKey, "tokens", totalTokensUsed);
                redisTemplate.opsForHash().increment(sceneKey, "latencyMs", latencyMs);
                redisTemplate.expire(sceneKey, Duration.ofDays(30)); // 保留30天

                log.debug("[AI Metrics] Recorded | scene={} | tokens={} | latency={}ms | success={}",
                         scene, totalTokensUsed, latencyMs, success);
            } catch (Exception ex) {
                log.warn("[AI Metrics] Redis error: {}", ex.getMessage());
            }
        }
    }

    /**
     * 记录调用（简化版，用于不知道 token 数的情况）。
     */
    public void recordCall(String scene, long latencyMs, boolean success) {
        recordCall(scene, 0, 0, latencyMs, success);
    }

    /**
     * 估算 token 数（简单实现：中文约2字符/token，英文约4字符/token）。
     */
    public int estimateTokens(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int chineseChars = 0;
        int otherChars = 0;
        for (char c : text.toCharArray()) {
            if (Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN) {
                chineseChars++;
            } else {
                otherChars++;
            }
        }
        return (chineseChars / 2) + (otherChars / 4) + 1;
    }

    /**
     * 获取今日统计。
     */
    public DailyStats getTodayStats() {
        String date = LocalDate.now().format(DATE_FMT);
        return getDailyStats(date);
    }

    /**
     * 获取指定日期的统计。
     */
    public DailyStats getDailyStats(String date) {
        if (!metricsEnabled) {
            // 返回内存统计
            return new DailyStats(
                date,
                totalCalls.get(),
                totalTokens.get(),
                totalErrors.get(),
                totalCalls.get() > 0 ? totalLatencyMs.get() / totalCalls.get() : 0,
                0.0 // 无法计算成本
            );
        }

        try {
            String dayKey = METRICS_PREFIX + "daily:" + date;
            Map<Object, Object> data = redisTemplate.opsForHash().entries(dayKey);

            long calls = getLong(data, "calls");
            long inputTokens = getLong(data, "inputTokens");
            long outputTokens = getLong(data, "outputTokens");
            long tokens = getLong(data, "totalTokens");
            long errors = getLong(data, "errors");
            long latencyMs = getLong(data, "latencyMs");
            long avgLatency = calls > 0 ? latencyMs / calls : 0;

            // 估算成本（基于 GPT-4 定价：$0.03/1K input, $0.06/1K output）
            double cost = (inputTokens * 0.00003) + (outputTokens * 0.00006);

            return new DailyStats(date, calls, tokens, errors, avgLatency, cost);
        } catch (Exception ex) {
            log.warn("[AI Metrics] Failed to get daily stats: {}", ex.getMessage());
            return new DailyStats(date, 0, 0, 0, 0, 0.0);
        }
    }

    /**
     * 获取场景统计。
     */
    public Map<String, SceneStats> getSceneStats(String date) {
        Map<String, SceneStats> result = new HashMap<>();
        if (!metricsEnabled) {
            return result;
        }

        try {
            for (String scene : new String[]{"assistant", "quiz", "grade", "rerank", "knowledge"}) {
                String sceneKey = METRICS_PREFIX + "scene:" + scene + ":" + date;
                Map<Object, Object> data = redisTemplate.opsForHash().entries(sceneKey);
                if (!data.isEmpty()) {
                    long calls = getLong(data, "calls");
                    long tokens = getLong(data, "tokens");
                    long latencyMs = getLong(data, "latencyMs");
                    long avgLatency = calls > 0 ? latencyMs / calls : 0;
                    result.put(scene, new SceneStats(scene, calls, tokens, avgLatency));
                }
            }
        } catch (Exception ex) {
            log.warn("[AI Metrics] Failed to get scene stats: {}", ex.getMessage());
        }

        return result;
    }

    /**
     * 定时日志输出（每小时）。
     */
    @Scheduled(cron = "0 0 * * * *")
    public void logHourlyStats() {
        DailyStats stats = getTodayStats();
        log.info("[AI Metrics] Hourly | calls={} | tokens={} | errors={} | avgLatency={}ms | cost=${}",
                stats.calls(), stats.tokens(), stats.errors(), stats.avgLatencyMs(), 
                String.format("%.4f", stats.estimatedCost()));
    }

    private long getLong(Map<Object, Object> data, String key) {
        Object val = data.get(key);
        if (val == null) return 0;
        if (val instanceof Number num) return num.longValue();
        try {
            return Long.parseLong(val.toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * 日统计数据。
     */
    public record DailyStats(
        String date,
        long calls,
        long tokens,
        long errors,
        long avgLatencyMs,
        double estimatedCost
    ) {}

    /**
     * 场景统计数据。
     */
    public record SceneStats(
        String scene,
        long calls,
        long tokens,
        long avgLatencyMs
    ) {}
}
