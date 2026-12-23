package com.example.learning.modules.work.model;

import java.time.LocalDateTime;

/**
 * 教师端待批改提交返回行。
 */
public record PendingSubmissionRowView(Long id,
                                      Long submissionId,
                                      Long assignmentId,
                                      String assignmentTitle,
                                      Long courseId,
                                      String courseName,
                                      Long studentId,
                                      String studentName,
                                      LocalDateTime submittedAt) {
}
