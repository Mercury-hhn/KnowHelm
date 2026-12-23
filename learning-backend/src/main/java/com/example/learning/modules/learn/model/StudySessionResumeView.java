package com.example.learning.modules.learn.model;

import com.example.learning.modules.learn.entity.StudySessionStatus;

import java.time.LocalDateTime;

/**
 * 学习会话恢复响应。
 */
public record StudySessionResumeView(Long sessionId,
                                    StudySessionStatus status,
                                    LocalDateTime startAt,
                                    LocalDateTime lastSeenAt) {
}
