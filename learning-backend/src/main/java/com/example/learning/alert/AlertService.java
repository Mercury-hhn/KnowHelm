package com.example.learning.alert;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 告警服务。
 * 检测学习进度异常、AI 调用异常、系统健康状态等。
 */
@Slf4j
@Service
public class AlertService {

    private static final String ALERT_PREFIX = "alert:";
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final StringRedisTemplate redisTemplate;
    private final boolean alertEnabled;
    private final int aiErrorThreshold;
    private final int aiLatencyThreshold;
    private final int learningGapDays;

    // 内存告警队列
    private final Map<String, Alert> activeAlerts = new ConcurrentHashMap<>();
    private final List<AlertHandler> handlers = new ArrayList<>();

    @Autowired(required = false)
    public AlertService(
            StringRedisTemplate redisTemplate,
            @Value("${alert.enabled:true}") boolean alertEnabled,
            @Value("${alert.ai.error-threshold:10}") int aiErrorThreshold,
            @Value("${alert.ai.latency-threshold-ms:5000}") int aiLatencyThreshold,
            @Value("${alert.learning.gap-days:7}") int learningGapDays) {
        this.redisTemplate = redisTemplate;
        this.alertEnabled = alertEnabled;
        this.aiErrorThreshold = aiErrorThreshold;
        this.aiLatencyThreshold = aiLatencyThreshold;
        this.learningGapDays = learningGapDays;
        
        log.info("[Alert] Service initialized | enabled={} | errorThreshold={} | latencyThreshold={}ms",
                alertEnabled, aiErrorThreshold, aiLatencyThreshold);
    }

    /**
     * 注册告警处理器。
     */
    public void registerHandler(AlertHandler handler) {
        handlers.add(handler);
        log.info("[Alert] Handler registered: {}", handler.getClass().getSimpleName());
    }

    /**
     * 触发告警。
     * P2-20 FIX: 使用Redis分布式锁确保幂等性
     */
    public void trigger(AlertType type, String source, String message, AlertLevel level) {
        if (!alertEnabled) {
            return;
        }

        String alertId = type.name() + ":" + source;

        // P2-20 FIX: 使用Redis分布式锁防止并发重复告警
        String lockKey = ALERT_PREFIX + "lock:" + alertId;
        Boolean acquired = false;
        if (redisTemplate != null) {
            try {
                // 尝试获取分布式锁（1小时有效期）
                acquired = redisTemplate.opsForValue()
                    .setIfAbsent(lockKey, "locked", Duration.ofHours(1));
                if (Boolean.FALSE.equals(acquired)) {
                    log.debug("[Alert] Suppressed duplicate (locked) | id={}", alertId);
                    return;
                }
            } catch (Exception ex) {
                log.warn("[Alert] Failed to acquire lock, falling back to local check: {}", ex.getMessage());
            }
        }

        // 本地内存检查（兜底）
        Alert existing = activeAlerts.get(alertId);
        if (existing != null &&
            Duration.between(existing.triggeredAt(), LocalDateTime.now()).toHours() < 1) {
            log.debug("[Alert] Suppressed duplicate | id={}", alertId);
            return;
        }

        Alert alert = new Alert(
            alertId,
            type,
            level,
            source,
            message,
            LocalDateTime.now()
        );

        activeAlerts.put(alertId, alert);

        // 持久化到 Redis
        persistAlert(alert);

        // 通知所有处理器
        for (AlertHandler handler : handlers) {
            try {
                handler.handle(alert);
            } catch (Exception ex) {
                log.error("[Alert] Handler error: {}", ex.getMessage());
            }
        }

        log.warn("[Alert] Triggered | type={} | level={} | source={} | message={}",
                type, level, source, message);
    }

    /**
     * 记录 AI 调用错误（达到阈值触发告警）。
     */
    public void recordAiError(String scene, String errorMsg) {
        String key = "ai_error:" + scene;
        int count = incrementErrorCount(key);
        
        if (count >= aiErrorThreshold) {
            trigger(
                AlertType.AI_ERROR_SPIKE,
                scene,
                String.format("AI 调用错误频发：场景[%s] 最近 %d 次错误，最新错误：%s", 
                             scene, count, errorMsg),
                AlertLevel.HIGH
            );
            resetErrorCount(key);
        }
    }

    /**
     * 记录 AI 调用延迟（超过阈值触发告警）。
     */
    public void recordAiLatency(String scene, long latencyMs) {
        if (latencyMs > aiLatencyThreshold) {
            trigger(
                AlertType.AI_HIGH_LATENCY,
                scene,
                String.format("AI 响应延迟过高：场景[%s] 延迟 %dms（阈值 %dms）", 
                             scene, latencyMs, aiLatencyThreshold),
                AlertLevel.MEDIUM
            );
        }
    }

    /**
     * 检测学习进度异常。
     * @param userId 用户ID
     * @param lastStudyDaysAgo 距离上次学习的天数
     */
    public void checkLearningGap(Long userId, int lastStudyDaysAgo) {
        if (lastStudyDaysAgo >= learningGapDays) {
            trigger(
                AlertType.LEARNING_GAP,
                "user:" + userId,
                String.format("用户[%d] 已 %d 天未学习，可能需要激活提醒", userId, lastStudyDaysAgo),
                AlertLevel.LOW
            );
        }
    }

    /**
     * 检测课程完成率异常。
     * @param courseId 课程ID
     * @param completionRate 完成率
     */
    public void checkLowCompletionRate(Long courseId, double completionRate) {
        if (completionRate < 0.1) { // 低于10%
            trigger(
                AlertType.LOW_COMPLETION_RATE,
                "course:" + courseId,
                String.format("课程[%d] 完成率过低(%.1f%%)，可能需要优化内容", 
                             courseId, completionRate * 100),
                AlertLevel.MEDIUM
            );
        }
    }

    /**
     * 获取活跃告警列表。
     */
    public List<Alert> getActiveAlerts() {
        return new ArrayList<>(activeAlerts.values());
    }

    /**
     * 确认告警（标记为已处理）。
     */
    public void acknowledge(String alertId, String handledBy) {
        Alert alert = activeAlerts.remove(alertId);
        if (alert != null) {
            log.info("[Alert] Acknowledged | id={} | by={}", alertId, handledBy);
            if (redisTemplate != null) {
                try {
                    redisTemplate.opsForHash().put(
                        ALERT_PREFIX + "acknowledged:" + alertId,
                        "handledBy", handledBy
                    );
                    redisTemplate.opsForHash().put(
                        ALERT_PREFIX + "acknowledged:" + alertId,
                        "acknowledgedAt", LocalDateTime.now().format(DT_FMT)
                    );
                } catch (Exception ex) {
                    log.warn("[Alert] Failed to persist acknowledgment: {}", ex.getMessage());
                }
            }
        }
    }

    /**
     * 定时清理过期告警（每小时）。
     */
    @Scheduled(cron = "0 30 * * * *")
    public void cleanupExpiredAlerts() {
        LocalDateTime expireTime = LocalDateTime.now().minusHours(24);
        activeAlerts.entrySet().removeIf(entry -> 
            entry.getValue().triggeredAt().isBefore(expireTime));
        log.debug("[Alert] Cleanup completed | active={}", activeAlerts.size());
    }

    private void persistAlert(Alert alert) {
        if (redisTemplate == null) {
            return;
        }
        try {
            String key = ALERT_PREFIX + "active:" + alert.id();
            redisTemplate.opsForHash().put(key, "type", alert.type().name());
            redisTemplate.opsForHash().put(key, "level", alert.level().name());
            redisTemplate.opsForHash().put(key, "source", alert.source());
            redisTemplate.opsForHash().put(key, "message", alert.message());
            redisTemplate.opsForHash().put(key, "triggeredAt", alert.triggeredAt().format(DT_FMT));
            redisTemplate.expire(key, Duration.ofDays(7));
        } catch (Exception ex) {
            log.warn("[Alert] Failed to persist alert: {}", ex.getMessage());
        }
    }

    private int incrementErrorCount(String key) {
        if (redisTemplate != null) {
            try {
                Long count = redisTemplate.opsForValue().increment(ALERT_PREFIX + "counter:" + key);
                redisTemplate.expire(ALERT_PREFIX + "counter:" + key, Duration.ofMinutes(10));
                return count != null ? count.intValue() : 1;
            } catch (Exception ex) {
                return 1;
            }
        }
        return 1;
    }

    private void resetErrorCount(String key) {
        if (redisTemplate != null) {
            try {
                redisTemplate.delete(ALERT_PREFIX + "counter:" + key);
            } catch (Exception e) {
                // FUNC-014 FIX: 补充日志记录
                log.warn("[ALERT] Failed to reset error count for key {}: {}", key, e.getMessage());
            }
        }
    }

    /**
     * 告警记录。
     */
    public record Alert(
        String id,
        AlertType type,
        AlertLevel level,
        String source,
        String message,
        LocalDateTime triggeredAt
    ) {}

    /**
     * 告警类型。
     */
    public enum AlertType {
        AI_ERROR_SPIKE,        // AI 错误频发
        AI_HIGH_LATENCY,       // AI 响应延迟
        LEARNING_GAP,          // 学习间断
        LOW_COMPLETION_RATE,   // 低完成率
        SYSTEM_HEALTH,         // 系统健康
        CUSTOM                 // 自定义
    }

    /**
     * 告警级别。
     */
    public enum AlertLevel {
        LOW,      // 低优先级，仅记录
        MEDIUM,   // 中等，需要关注
        HIGH,     // 高优先级，需要处理
        CRITICAL  // 紧急，立即处理
    }

    /**
     * 告警处理器接口。
     */
    @FunctionalInterface
    public interface AlertHandler {
        void handle(Alert alert);
    }
}
