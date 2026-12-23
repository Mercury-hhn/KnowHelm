package com.example.learning.modules.stats.model;

import com.example.learning.ai.EvidenceItem;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 教师干预 Copilot 视图。
 */
public record TeacherInterventionCopilotView(List<InterventionItem> items) {

    public record InterventionItem(Long userId,
                                   String nickname,
                                   LocalDateTime lastActiveAt,
                                   Long courseId,
                                   String courseTitle,
                                   List<String> riskReasons,
                                   List<String> weakPoints,
                                   List<String> actions,
                                   String messageTemplate,
                                   List<EvidenceItem> evidence) {
    }
}
