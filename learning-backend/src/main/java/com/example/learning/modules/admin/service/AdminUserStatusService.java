package com.example.learning.modules.admin.service;

import com.example.learning.modules.admin.entity.AdminUserStatus;
import com.example.learning.modules.admin.mapper.AdminUserStatusMapper;
import com.example.learning.common.exception.BizException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;

import jakarta.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 管理端用户启停状态服务：优先持久化到数据库；内存兜底只能显式用于本地开发。
 * FUNC-004 FIX: 添加缓存层减少数据库查询
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminUserStatusService {

    private static final long PERSISTENCE_RETRY_DELAY_MILLIS = 1_000L;

    private final AdminUserStatusMapper adminUserStatusMapper;
    private final JdbcTemplate jdbcTemplate;
    private final Map<Long, Boolean> fallbackStatus = new ConcurrentHashMap<>();
    @Value("${admin.user-status.memory-fallback-enabled:false}")
    private boolean memoryFallbackEnabled;
    private volatile boolean persistenceReady = true;
    private volatile long nextPersistenceRetryAtMillis;

    @PostConstruct
    public void ensureTable() {
        try {
            jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS admin_user_status (
                    user_id BIGINT PRIMARY KEY,
                    enabled BOOLEAN NOT NULL DEFAULT TRUE,
                    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);
        } catch (Exception ex) {
            markPersistenceUnavailable();
            log.warn("[ADMIN][STATUS] persistence unavailable; memory fallback enabled={}", memoryFallbackEnabled, ex);
        }
    }

    public Map<Long, Boolean> getEnabledMap(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        if (!ensurePersistenceReady()) {
            return statusWhenPersistenceUnavailable(userIds);
        }
        try {
            Map<Long, Boolean> result = new HashMap<>();
            adminUserStatusMapper.selectBatchIds(userIds).forEach(status ->
                result.put(status.getUserId(), Boolean.TRUE.equals(status.getEnabled()))
            );
            return result;
        } catch (Exception ex) {
            markPersistenceUnavailable();
            log.warn("[ADMIN][STATUS] read status failed; memory fallback enabled={}", memoryFallbackEnabled, ex);
            return statusWhenPersistenceUnavailable(userIds);
        }
    }

    // FUNC-004 FIX: 添加缓存清除
    @CacheEvict(value = "userStatus", key = "#userId")
    public void saveStatus(Long userId, boolean enabled) {
        if (!ensurePersistenceReady()) {
            if (!memoryFallbackEnabled) {
                throw persistenceUnavailable();
            }
            fallbackStatus.put(userId, enabled);
            return;
        }
        try {
            AdminUserStatus current = adminUserStatusMapper.selectById(userId);
            LocalDateTime now = LocalDateTime.now();
            if (current == null) {
                AdminUserStatus create = new AdminUserStatus();
                create.setUserId(userId);
                create.setEnabled(enabled);
                create.setUpdatedAt(now);
                adminUserStatusMapper.insert(create);
                fallbackStatus.remove(userId);
                return;
            }
            current.setEnabled(enabled);
            current.setUpdatedAt(now);
            adminUserStatusMapper.updateById(current);
            fallbackStatus.remove(userId);
        } catch (Exception ex) {
            markPersistenceUnavailable();
            log.warn("[ADMIN][STATUS] write status failed; memory fallback enabled={}", memoryFallbackEnabled, ex);
            if (memoryFallbackEnabled) {
                fallbackStatus.put(userId, enabled);
                return;
            }
            throw persistenceUnavailable();
        }
    }

    // FUNC-004 FIX: 添加缓存，TTL 5分钟
    @Cacheable(value = "userStatus", key = "#userId", unless = "#result == false")
    public boolean isEnabled(Long userId) {
        if (userId == null) {
            return false;
        }
        return getEnabledMap(java.util.List.of(userId)).getOrDefault(userId, true);
    }

    public void removeStatus(Long userId) {
        fallbackStatus.remove(userId);
        if (!ensurePersistenceReady()) {
            // The user row has already been removed by the caller; a missing status row is harmless.
            return;
        }
        try {
            adminUserStatusMapper.deleteById(userId);
        } catch (Exception ex) {
            markPersistenceUnavailable();
            log.warn("[ADMIN][STATUS] delete status failed; memory fallback enabled={}", memoryFallbackEnabled, ex);
        }
    }

    private boolean ensurePersistenceReady() {
        if (persistenceReady) {
            return true;
        }
        long now = System.currentTimeMillis();
        if (now < nextPersistenceRetryAtMillis) {
            return false;
        }
        synchronized (this) {
            if (persistenceReady) {
                return true;
            }
            now = System.currentTimeMillis();
            if (now < nextPersistenceRetryAtMillis) {
                return false;
            }
            try {
                jdbcTemplate.execute("""
                    CREATE TABLE IF NOT EXISTS admin_user_status (
                        user_id BIGINT PRIMARY KEY,
                        enabled BOOLEAN NOT NULL DEFAULT TRUE,
                        updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                    )
                    """);
                persistenceReady = true;
                nextPersistenceRetryAtMillis = 0L;
                log.info("[ADMIN][STATUS] persistence connection recovered");
                return true;
            } catch (Exception ex) {
                markPersistenceUnavailable();
                log.warn("[ADMIN][STATUS] persistence recovery probe failed; memory fallback enabled={}",
                    memoryFallbackEnabled, ex);
                return false;
            }
        }
    }

    private void markPersistenceUnavailable() {
        persistenceReady = false;
        nextPersistenceRetryAtMillis = System.currentTimeMillis() + PERSISTENCE_RETRY_DELAY_MILLIS;
    }

    private Map<Long, Boolean> statusWhenPersistenceUnavailable(Collection<Long> userIds) {
        if (memoryFallbackEnabled) {
            return fromFallback(userIds);
        }
        throw persistenceUnavailable();
    }

    private BizException persistenceUnavailable() {
        return new BizException(503, "用户状态存储暂不可用，请稍后重试");
    }

    private Map<Long, Boolean> fromFallback(Collection<Long> userIds) {
        Map<Long, Boolean> result = new HashMap<>();
        userIds.forEach(id -> {
            if (fallbackStatus.containsKey(id)) {
                result.put(id, fallbackStatus.get(id));
            }
        });
        return result;
    }
}
