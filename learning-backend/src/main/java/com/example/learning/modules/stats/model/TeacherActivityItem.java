package com.example.learning.modules.stats.model;

import java.time.LocalDateTime;

/**
 * 教师端活动流项目：聚合公告、作业、AI 等事件，为前端提供统一展示结构。
 */
public record TeacherActivityItem(
    ActivityType type,
    String id,
    String title,
    String summary,
    String status,
    LocalDateTime timestamp,
    String link,
    String courseTitle,
    String className,
    Long pendingCount
) {

    public enum ActivityType {
        NOTICE,
        ASSIGNMENT_PENDING,
        ASSIGNMENT_DEADLINE
    }
}

