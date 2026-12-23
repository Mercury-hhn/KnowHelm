package com.example.learning.modules.notification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.util.Collection;

/**
 * 实时通知推送服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final SimpMessagingTemplate messagingTemplate;
    private final NotificationHistoryService notificationHistoryService;

    /**
     * 推送通知给指定用户。
     */
    public void pushToUser(Long userId, NotificationMessage notification) {
        if (userId == null || notification == null) {
            return;
        }

        // 仅用户级通知做持久化，离线补发/历史查询依赖该表
        try {
            NotificationHistoryService.StoredNotification stored = notificationHistoryService.store(userId, notification);
            if (stored != null && stored.id() != null) {
                notification.setId(stored.id().toString());
            }
            if (stored != null && stored.createdAt() != null) {
                notification.setCreatedAt(stored.createdAt());
                notification.setTimestamp(stored.createdAt().atZone(java.time.ZoneId.systemDefault()).toInstant().toString());
            }
            notification.setRead(false);
        } catch (Exception ex) {
            log.warn("[WS] Persist notification failed user={} type={} err={}", userId, notification.getType(), ex.getMessage());
        }

        String destination = "/queue/notifications";
        messagingTemplate.convertAndSendToUser(
            userId.toString(),
            destination,
            notification
        );
        log.info("[WS] Push to user={} type={} title={}", userId, notification.getType(), notification.getTitle());
    }

    /**
     * 批量推送通知给多个用户。
     */
    public void pushToUsers(Collection<Long> userIds, NotificationMessage notification) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        for (Long userId : userIds) {
            pushToUser(userId, notification);
        }
    }

    /**
     * 推送通知给班级所有成员。
     */
    public void pushToClass(Long classId, NotificationMessage notification) {
        if (classId == null || notification == null) {
            return;
        }
        String destination = "/topic/class/" + classId;
        messagingTemplate.convertAndSend(destination, notification);
        log.info("[WS] Broadcast to class={} type={}", classId, notification.getType());
    }

    /**
     * 推送通知给课程所有学员。
     */
    public void pushToCourse(Long courseId, NotificationMessage notification) {
        if (courseId == null || notification == null) {
            return;
        }
        String destination = "/topic/course/" + courseId;
        messagingTemplate.convertAndSend(destination, notification);
        log.info("[WS] Broadcast to course={} type={}", courseId, notification.getType());
    }

    /**
     * 全站广播。
     */
    public void broadcast(NotificationMessage notification) {
        if (notification == null) {
            return;
        }
        String destination = "/topic/global";
        messagingTemplate.convertAndSend(destination, notification);
        log.info("[WS] Global broadcast type={}", notification.getType());
    }
}
