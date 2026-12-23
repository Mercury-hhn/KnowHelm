package com.example.learning.modules.work.model;

import java.time.LocalDateTime;

public record AssignmentAuditView(Long id,
                                  Long assignmentId,
                                  Long courseId,
                                  Long classId,
                                  Long submissionId,
                                  Long operatorId,
                                  String operatorName,
                                  String action,
                                  String source,
                                  Integer beforeScore,
                                  Integer afterScore,
                                  String message,
                                  boolean aiUsed,
                                  LocalDateTime createdAt) {
}
