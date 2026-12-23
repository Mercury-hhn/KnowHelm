package com.example.learning.modules.learn.model;

import com.example.learning.modules.learn.entity.StudySessionStatus;

import java.time.LocalDateTime;

/**
 * 学习会话心跳响应。
 */
public record StudySessionHeartbeatView(Long sessionId,
                                       StudySessionStatus status,
                                       LocalDateTime lastSeenAt) {
}
