package com.example.learning.modules.notification;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.common.util.SecurityUtils;

import lombok.extern.slf4j.Slf4j;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 通知 API 控制器：提供通知历史查询、已读标记与清理等功能。
 */
@Slf4j
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private static final int MAX_NOTIFICATIONS_PER_USER = 100;

    private final NotificationHistoryService notificationHistoryService;

    public NotificationController(NotificationHistoryService notificationHistoryService) {
        this.notificationHistoryService = notificationHistoryService;
    }

    /**
     * 获取用户离线期间错过的未读通知。
     */
    @GetMapping("/missed")
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    public ApiResponse<List<NotificationMessage>> getMissedNotifications(
            @RequestParam(required = false) String since,
            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        List<NotificationMessage> result = notificationHistoryService.listMissed(userId, since, MAX_NOTIFICATIONS_PER_USER);
        log.info("[Notification][MISSED] user={} count={}", userId, result.size());
        return ApiResponse.ok(result);
    }

    /**
     * 获取用户的通知历史。
     */
    @GetMapping("/history")
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    public ApiResponse<List<NotificationMessage>> getNotificationHistory(
            @RequestParam(defaultValue = "50") int limit,
            Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        return ApiResponse.ok(notificationHistoryService.listHistory(userId, limit, MAX_NOTIFICATIONS_PER_USER));
    }

    /**
     * 获取未读通知数量。
     */
    @GetMapping("/unread-count")
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    public ApiResponse<UnreadCountView> getUnreadCount(Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        long count = notificationHistoryService.unreadCount(userId);
        return ApiResponse.ok(new UnreadCountView(count));
    }

    /**
     * 未读数量视图。
     */
    public record UnreadCountView(long count) {
    }

    /**
     * 标记通知为已读。
     */
    @PutMapping("/{notificationId}/read")
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    public ApiResponse<Void> markAsRead(@PathVariable Long notificationId,
                                        Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        notificationHistoryService.markAsRead(userId, notificationId);
        return ApiResponse.ok(null);
    }

    /**
     * 标记所有通知为已读。
     */
    @PutMapping("/read-all")
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    public ApiResponse<Void> markAllAsRead(Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        notificationHistoryService.markAllAsRead(userId);
        return ApiResponse.ok(null);
    }

    /**
     * 兼容旧前端路径：/mark-all-read。
     */
    @PutMapping("/mark-all-read")
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    public ApiResponse<Void> markAllAsReadAlias(Authentication authentication) {
        return markAllAsRead(authentication);
    }

    /**
     * 清除用户的所有通知。
     */
    @DeleteMapping("/clear")
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    public ApiResponse<Void> clearNotifications(Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        notificationHistoryService.clearAll(userId);
        return ApiResponse.ok(null);
    }

    /**
     * 删除单条通知。
     */
    @DeleteMapping("/{notificationId}")
    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    public ApiResponse<Void> deleteNotification(@PathVariable Long notificationId,
                                                Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        notificationHistoryService.deleteOne(userId, notificationId);
        return ApiResponse.ok(null);
    }
}
