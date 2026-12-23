package com.example.learning.audit;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;

/**
 * 审计日志服务
 * 修复 SECURITY-09: 安全事件日志不足
 *
 * 为敏感操作提供完整的审计跟踪，包括：
 * - 密码重置、角色变更、权限修改
 * - 敏感数据访问、批量操作
 * - 未授权访问尝试
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    /**
     * 异步记录审计事件
     * 使用REQUIRES_NEW确保即使主事务回滚，审计日志也会被保存
     */
    @Async
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logAsync(AuditEventType eventType, Long userId, String username,
                         String resource, String action, boolean success, String details) {
        try {
            AuditLog auditLog = AuditLog.builder()
                .eventType(eventType.name())
                .userId(userId)
                .username(username)
                .resource(resource)
                .action(action)
                .success(success)
                .details(details)
                .timestamp(LocalDateTime.now())
                .build();

            // 尝试获取HTTP请求信息
            enrichWithRequestInfo(auditLog);

            auditLogRepository.insert(auditLog);
        } catch (Exception e) {
            // 审计日志失败不应该影响业务操作
            log.error("[AUDIT] Failed to log audit event: eventType={}, userId={}, resource={}",
                eventType, userId, resource, e);
        }
    }

    /**
     * 同步记录审计事件（用于关键操作）
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logSync(AuditEventType eventType, Long userId, String username,
                        String resource, String action, boolean success, String details) {
        try {
            AuditLog auditLog = AuditLog.builder()
                .eventType(eventType.name())
                .userId(userId)
                .username(username)
                .resource(resource)
                .action(action)
                .success(success)
                .timestamp(LocalDateTime.now())
                .details(details)
                .build();

            enrichWithRequestInfo(auditLog);
            auditLogRepository.insert(auditLog);

            log.info("[AUDIT] {} | user={} | resource={} | action={} | success={}",
                eventType, username, resource, action, success);
        } catch (Exception e) {
            log.error("[AUDIT] Failed to log audit event synchronously: eventType={}, userId={}",
                eventType, userId, e);
        }
    }

    /**
     * 记录失败事件
     */
    @Async
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logFailure(AuditEventType eventType, Long userId, String username,
                          String resource, String action, String failureReason) {
        try {
            AuditLog auditLog = AuditLog.builder()
                .eventType(eventType.name())
                .userId(userId)
                .username(username)
                .resource(resource)
                .action(action)
                .success(false)
                .failureReason(failureReason)
                .timestamp(LocalDateTime.now())
                .build();

            enrichWithRequestInfo(auditLog);
            auditLogRepository.insert(auditLog);

            log.warn("[AUDIT][FAILURE] {} | user={} | resource={} | reason={}",
                eventType, username, resource, failureReason);
        } catch (Exception e) {
            log.error("[AUDIT] Failed to log failure event: eventType={}, userId={}",
                eventType, userId, e);
        }
    }

    /**
     * 记录未授权访问尝试
     */
    @Async
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logUnauthorizedAccess(Long userId, String username, String resource, String action) {
        logFailure(AuditEventType.UNAUTHORIZED_ACCESS_ATTEMPT, userId, username,
                   resource, action, "Access denied");
    }

    /**
     * 从HTTP请求中提取信息
     */
    private void enrichWithRequestInfo(AuditLog auditLog) {
        try {
            ServletRequestAttributes attributes =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null) {
                HttpServletRequest request = attributes.getRequest();
                auditLog.setIpAddress(getClientIpAddress(request));
                auditLog.setUserAgent(request.getHeader("User-Agent"));
            }
        } catch (Exception e) {
            // 在非Web环境下（如定时任务）可能获取不到请求信息
            log.debug("[AUDIT] Unable to extract request info: {}", e.getMessage());
        }
    }

    /**
     * 获取客户端真实IP地址
     */
    private String getClientIpAddress(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("X-Real-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        }
        // 如果有多个代理，取第一个真实IP
        if (ip != null && ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        return ip;
    }

    /**
     * 检查用户失败尝试次数（用于速率限制）
     */
    public long countRecentFailedAttempts(Long userId, AuditEventType eventType, int minutes) {
        LocalDateTime since = LocalDateTime.now().minusMinutes(minutes);
        return auditLogRepository.countFailedAttemptsSince(userId, eventType.name(), since);
    }

    /**
     * 检查IP失败尝试次数（用于速率限制）
     */
    public long countRecentFailedAttemptsByIp(String ipAddress, AuditEventType eventType, int minutes) {
        LocalDateTime since = LocalDateTime.now().minusMinutes(minutes);
        return auditLogRepository.countFailedAttemptsByIpSince(ipAddress, eventType.name(), since);
    }
}
