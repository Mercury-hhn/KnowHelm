package com.example.learning.modules.audit.model;

import java.time.LocalDateTime;

/**
 * 管理端播客审核列表视图。
 */
public record PodcastReviewView(
    Long id,
    Long userId,
    String userName,
    Long courseId,
    Long sectionId,
    String title,
    String status,
    String audioUrl,
    Integer durationSeconds,
    String reviewComment,
    LocalDateTime reviewedAt,
    LocalDateTime createdAt,
    LocalDateTime updatedAt
) {}
