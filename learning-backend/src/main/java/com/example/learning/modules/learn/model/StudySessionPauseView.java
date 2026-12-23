package com.example.learning.modules.learn.model;

import com.example.learning.modules.learn.entity.StudySessionStatus;

import java.time.LocalDateTime;

/**
 * 学习会话暂停响应。
 */
public record StudySessionPauseView(Long sessionId,
                                   StudySessionStatus status,
                                   LocalDateTime endAt,
                                   Integer durationSeconds) {
}
