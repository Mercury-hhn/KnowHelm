package com.example.learning.modules.classroom.model;

import java.time.LocalDateTime;

public record ClassActivityLogView(Long id,
                                   Long classId,
                                   String className,
                                   Long courseId,
                                   String courseTitle,
                                   Long userId,
                                   String userName,
                                   String activityType,
                                   String title,
                                   String summary,
                                   Integer importance,
                                   String payload,
                                   LocalDateTime occurredAt) {
}
