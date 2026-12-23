package com.example.learning.modules.learn.model;

import com.example.learning.modules.learn.entity.StudySessionStatus;

import java.time.LocalDateTime;

/**
 * 学习会话开始响应。
 */
public record StudySessionStartView(Long sessionId,
                                   StudySessionStatus status,
                                   LocalDateTime startAt) {
}
