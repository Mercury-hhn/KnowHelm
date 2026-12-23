package com.example.learning.modules.notification;

import com.example.learning.modules.notification.entity.Notification;
import com.example.learning.modules.notification.mapper.NotificationMapper;
import com.example.learning.common.exception.BizException;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Objects;

/**
 * 通知历史服务：负责通知的持久化、查询与已读状态管理。
 */
@Slf4j
@Service
public class NotificationHistoryService {

    private final NotificationMapper notificationMapper;

    public NotificationHistoryService(NotificationMapper notificationMapper) {
        this.notificationMapper = notificationMapper;
    }

    /**
     * 获取用户离线期间错过的未读通知。
     */
    public List<NotificationMessage> listMissed(Long userId, String since, int maxLimit) {
        if (userId == null) {
            return List.of();
        }

        LambdaQueryWrapper<Notification> wrapper = new LambdaQueryWrapper<Notification>()
            .eq(Notification::getUserId, userId)
            .eq(Notification::getRead, false)
            .orderByDesc(Notification::getCreatedAt)
            .last("LIMIT " + sanitizeLimit(maxLimit, maxLimit));

        if (StringUtils.hasText(since)) {
            try {
                LocalDateTime sinceTime = LocalDateTime.parse(since.replace("Z", ""));
                wrapper.gt(Notification::getCreatedAt, sinceTime);
            } catch (DateTimeParseException ex) {
                log.warn("[Notification] since 参数解析失败: since={}", since);
                return List.of();
            }
        }

        List<Notification> notifications = notificationMapper.selectList(wrapper);
        if (notifications == null || notifications.isEmpty()) {
            return List.of();
        }

        return notifications.stream().map(this::toMessage).toList();
    }

    /**
     * 获取用户通知历史。
     */
    public List<NotificationMessage> listHistory(Long userId, int limit, int maxLimit) {
        if (userId == null) {
            return List.of();
        }

        int actualLimit = sanitizeLimit(limit, maxLimit);
        LambdaQueryWrapper<Notification> wrapper = new LambdaQueryWrapper<Notification>()
            .eq(Notification::getUserId, userId)
            .orderByDesc(Notification::getCreatedAt)
            .last("LIMIT " + actualLimit);
        List<Notification> notifications = notificationMapper.selectList(wrapper);
        if (notifications == null || notifications.isEmpty()) {
            return List.of();
        }
        return notifications.stream().map(this::toMessage).toList();
    }

    /**
     * 获取用户未读通知数量。
     */
    public long unreadCount(Long userId) {
        if (userId == null) {
            return 0L;
        }
        Long count = notificationMapper.selectCount(
            new LambdaQueryWrapper<Notification>()
                .eq(Notification::getUserId, userId)
                .eq(Notification::getRead, false)
        );
        return count == null ? 0L : count;
    }

    /**
     * 标记指定通知为已读（校验归属）。
     */
    public void markAsRead(Long userId, Long notificationId) {
        if (userId == null || notificationId == null) {
            throw new BizException(404, "通知不存在或无权访问");
        }
        Notification notification = notificationMapper.selectById(notificationId);
        if (notification == null || !Objects.equals(notification.getUserId(), userId)) {
            throw new BizException(404, "通知不存在或无权访问");
        }
        if (Boolean.TRUE.equals(notification.getIsRead())) {
            return;
        }
        notification.setIsRead(true);
        notification.setReadAt(LocalDateTime.now());
        notificationMapper.updateById(notification);
    }

    /**
     * 标记用户所有未读通知为已读。
     */
    public void markAllAsRead(Long userId) {
        if (userId == null) {
            return;
        }
        Notification update = new Notification();
        update.setIsRead(true);
        update.setReadAt(LocalDateTime.now());
        notificationMapper.update(update,
            new LambdaQueryWrapper<Notification>()
                .eq(Notification::getUserId, userId)
                .eq(Notification::getRead, false)
        );
    }

    /**
     * 清空用户所有通知。
     */
    public void clearAll(Long userId) {
        if (userId == null) {
            return;
        }
        notificationMapper.delete(new LambdaQueryWrapper<Notification>().eq(Notification::getUserId, userId));
    }

    /**
     * 删除单条通知（校验归属）。
     */
    public void deleteOne(Long userId, Long notificationId) {
        if (userId == null || notificationId == null) {
            throw new BizException(404, "通知不存在或无权访问");
        }
        Notification notification = notificationMapper.selectById(notificationId);
        if (notification == null || !Objects.equals(notification.getUserId(), userId)) {
            throw new BizException(404, "通知不存在或无权访问");
        }
        notificationMapper.deleteById(notificationId);
    }

    /**
     * 持久化存储一条通知记录。
     */
    @Transactional(propagation = Propagation.NESTED)
    public StoredNotification store(Long userId, NotificationMessage message) {
        if (userId == null || message == null) {
            return new StoredNotification(null, null);
        }

        Notification notification = new Notification();
        notification.setUserId(userId);
        notification.setType(message.getType() != null ? message.getType() : "SYSTEM");
        notification.setTitle(message.getTitle());
        notification.setContent(message.getContent());
        notification.setLink(message.getLink());
        notification.setIsRead(false);
        notification.setCreatedAt(LocalDateTime.now());

        notificationMapper.insert(notification);
        return new StoredNotification(notification.getId(), notification.getCreatedAt());
    }

    /**
     * 将数据库实体转换为消息对象。
     */
    private NotificationMessage toMessage(Notification n) {
        NotificationMessage msg = new NotificationMessage();
        msg.setId(n.getId() != null ? n.getId().toString() : null);
        msg.setType(n.getType());
        msg.setTitle(n.getTitle());
        msg.setContent(n.getContent());
        msg.setLink(n.getLink());
        msg.setRead(n.getIsRead() != null && n.getIsRead());
        if (n.getCreatedAt() != null) {
            msg.setTimestamp(n.getCreatedAt().atZone(ZoneId.systemDefault()).toInstant().toString());
            msg.setCreatedAt(n.getCreatedAt());
        }
        return msg;
    }

    public record StoredNotification(Long id, LocalDateTime createdAt) {
    }

    private int sanitizeLimit(int limit, int maxLimit) {
        int resolved = limit <= 0 ? maxLimit : limit;
        return Math.max(1, Math.min(resolved, maxLimit));
    }
}
