package com.example.learning.modules.learn.model;

import com.example.learning.modules.learn.entity.StudySessionStatus;

import java.time.LocalDateTime;

/**
 * 学习会话结束响应。
 */
public record StudySessionFinishView(Long sessionId,
                                    StudySessionStatus status,
                                    LocalDateTime endAt,
                                    Integer durationSeconds) {
}
