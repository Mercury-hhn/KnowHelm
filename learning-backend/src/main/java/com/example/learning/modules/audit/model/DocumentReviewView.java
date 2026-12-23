package com.example.learning.modules.audit.model;

import java.time.LocalDateTime;

/**
 * 管理端文档审核列表视图。
 */
public record DocumentReviewView(
    Long id,
    Long userId,
    String userName,
    Long courseId,
    Long classId,
    String visibility,
    String fileName,
    String fileType,
    String fileUrl,
    String status,
    Integer chunkCount,
    LocalDateTime uploadTime
) {}
