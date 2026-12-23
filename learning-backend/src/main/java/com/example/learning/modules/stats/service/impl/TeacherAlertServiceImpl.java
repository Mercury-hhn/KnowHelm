package com.example.learning.modules.stats.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.modules.classroom.entity.ClassActivityLog;
import com.example.learning.modules.classroom.mapper.ClassActivityLogMapper;
import com.example.learning.modules.classroom.service.ClassActivityLogService;
import com.example.learning.modules.profile.model.TeacherAlertSettings;
import com.example.learning.modules.stats.model.TeacherReport;
import com.example.learning.modules.stats.service.TeacherAlertService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * 默认教师告警实现：以课堂活动日志的形式写入站内提醒，避免重复触发。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TeacherAlertServiceImpl implements TeacherAlertService {

    static final String TYPE_COMPLETION = "ALERT_COMPLETION";
    static final String TYPE_RISK = "ALERT_RISK";

    private static final Duration DEDUP_WINDOW = Duration.ofHours(12);

    private final ClassActivityLogService classActivityLogService;
    private final ClassActivityLogMapper classActivityLogMapper;
    private final ObjectMapper objectMapper;

    @Override
    public void publishAlerts(Long teacherId,
                              TeacherReport.TeacherReportSummary summary,
                              TeacherAlertSettings settings) {
        if (teacherId == null || summary == null || settings == null) {
            return;
        }
        double completionRate = summary.assignmentCompletionRate();
        double completionThreshold = settings.getCompletionThreshold();
        if (isCompletionAlert(completionRate, completionThreshold)
            && !hasRecentAlert(teacherId, TYPE_COMPLETION)) {
            appendAlert(teacherId, TYPE_COMPLETION,
                "Assignment completion alert",
                String.format("Current completion rate %.1f%% is below the alert threshold %.1f%%.",
                    completionRate, completionThreshold),
                Map.of(
                    "metric", "completionRate",
                    "value", round(completionRate),
                    "threshold", round(completionThreshold)
                ),
                3);
        }

        double riskRatio = summary.riskRatio();
        double riskThreshold = settings.getRiskThreshold();
        if (isRiskAlert(riskRatio, riskThreshold)
            && !hasRecentAlert(teacherId, TYPE_RISK)) {
            appendAlert(teacherId, TYPE_RISK,
                "Learner risk alert",
                String.format("Risk ratio %.1f%% exceeds the alert threshold %.1f%%. Please review learners at risk.",
                    riskRatio, riskThreshold),
                Map.of(
                    "metric", "riskRatio",
                    "value", round(riskRatio),
                    "threshold", round(riskThreshold),
                    "riskStudents", summary.riskStudents()
                ),
                4);
        }
    }

    private boolean isCompletionAlert(double value, double threshold) {
        return threshold > 0 && value + 0.0001 < threshold;
    }

    private boolean isRiskAlert(double value, double threshold) {
        return threshold > 0 && value - 0.0001 > threshold;
    }

    private boolean hasRecentAlert(Long teacherId, String type) {
        LocalDateTime windowStart = LocalDateTime.now().minus(DEDUP_WINDOW);
        Long count = classActivityLogMapper.selectCount(new LambdaQueryWrapper<ClassActivityLog>()
            .eq(ClassActivityLog::getUserId, teacherId)
            .eq(ClassActivityLog::getActivityType, type)
            .ge(ClassActivityLog::getOccurredAt, windowStart));
        return count != null && count > 0;
    }

    private void appendAlert(Long teacherId,
                             String type,
                             String title,
                             String summary,
                             Map<String, Object> payload,
                             int importance) {
        ClassActivityLog entry = new ClassActivityLog();
        entry.setActivityType(type);
        entry.setTitle(title);
        entry.setSummary(summary);
        entry.setUserId(teacherId);
        entry.setImportance(importance);
        LocalDateTime now = LocalDateTime.now();
        entry.setOccurredAt(now);
        entry.setCreatedAt(now);
        try {
            entry.setPayload(objectMapper.writeValueAsString(payload));
        } catch (JsonProcessingException e) {
            entry.setPayload(null);
            log.warn("[TEACHER_ALERT] failed to serialize payload type={}", type, e);
        }
        classActivityLogService.append(entry);
    }

    private double round(double value) {
        return Math.round(value * 10d) / 10d;
    }
}
