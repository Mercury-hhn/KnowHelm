package com.example.learning.modules.learn.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 学习路径前端视图。
 */
public record LearningPathClientView(Long id,
                                    Long courseId,
                                    String pathType,
                                    String status,
                                    List<LearningPathClientItemView> path,
                                    int masteredCount,
                                    int totalCount,
                                    int progressPercent,
                                    String aiReason,
                                    Double aiConfidence,
                                    LocalDateTime updatedAt) {
}
