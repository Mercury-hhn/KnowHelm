package com.example.learning.modules.stats.model;

/**
 * 教师端章节完成率统计视图。
 */
public record TeacherSectionStatView(
    Long id,
    String title,
    Long courseId,
    double completionRate,
    int difficulty,
    int totalStudents,
    int completedStudents
) {
}
