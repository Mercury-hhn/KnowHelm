package com.example.learning.modules.work.service;

import com.example.learning.modules.classroom.entity.ClassActivityLog;
import com.example.learning.modules.classroom.service.ClassActivityLogService;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.AssignmentAudit;
import com.example.learning.modules.work.entity.Submission;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * 作业事件子服务：统一处理审计记录与活动日志写入。
 */
@Slf4j
@Service
public class AssignmentEventSubService {

    private final AssignmentAuditService assignmentAuditService;
    private final ClassActivityLogService classActivityLogService;
    private final ObjectMapper objectMapper;

    public AssignmentEventSubService(AssignmentAuditService assignmentAuditService,
                                    ClassActivityLogService classActivityLogService,
                                    ObjectMapper objectMapper) {
        this.assignmentAuditService = assignmentAuditService;
        this.classActivityLogService = classActivityLogService;
        this.objectMapper = objectMapper;
    }

    public void recordAudit(Assignment assignment,
                            Submission before,
                            Submission after,
                            Long operatorId,
                            String action,
                            boolean aiUsed,
                            String message,
                            String source) {
        if (assignment == null || operatorId == null) {
            return;
        }
        AssignmentAudit audit = new AssignmentAudit();
        audit.setAssignmentId(assignment.getId());
        Long submissionId = after != null ? after.getId() : before != null ? before.getId() : null;
        audit.setSubmissionId(submissionId);
        audit.setOperatorId(operatorId);
        audit.setAction(action);
        audit.setSource(source);
        audit.setBeforeScore(before != null && before.getScore() != null ? BigDecimal.valueOf(before.getScore()) : null);
        audit.setAfterScore(after != null && after.getScore() != null ? BigDecimal.valueOf(after.getScore()) : null);
        audit.setBeforeState(toJson(snapshotSubmission(before)));
        audit.setAfterState(toJson(snapshotSubmission(after)));
        audit.setMessage(message);
        audit.setAiUsed(aiUsed);
        audit.setCreatedAt(LocalDateTime.now());
        try {
            assignmentAuditService.record(audit);
        } catch (Exception ex) {
            log.error("[AUDIT] record failed assignment={} submission={} action={}",
                assignment.getId(), submissionId, action, ex);
            throw new IllegalStateException("作业审计记录失败", ex);
        }
    }

    public void logAssignmentActivity(Assignment assignment,
                                      Long actorId,
                                      String activityType,
                                      String summary,
                                      Map<String, Object> payload,
                                      int importance,
                                      LocalDateTime occurredAt) {
        if (assignment == null) {
            return;
        }
        ClassActivityLog logEntry = new ClassActivityLog();
        logEntry.setClassId(assignment.getClassId());
        logEntry.setCourseId(assignment.getCourseId());
        logEntry.setUserId(actorId);
        logEntry.setActivityType(activityType);
        logEntry.setTitle(assignment.getTitle());
        logEntry.setSummary(summary);
        logEntry.setPayload(toJson(payload));
        logEntry.setImportance(Math.max(0, importance));
        logEntry.setOccurredAt(occurredAt != null ? occurredAt : LocalDateTime.now());
        try {
            classActivityLogService.append(logEntry);
        } catch (Exception ex) {
            log.error("[ACTIVITY] record failed assignment={} type={}",
                assignment.getId(), activityType, ex);
            throw new IllegalStateException("班级活动日志写入失败", ex);
        }
    }

    private Map<String, Object> snapshotSubmission(Submission submission) {
        if (submission == null) {
            return null;
        }
        Map<String, Object> map = new HashMap<>();
        map.put("submissionId", submission.getId());
        map.put("userId", submission.getUserId());
        map.put("score", submission.getScore());
        map.put("aiComment", submission.getAiComment());
        map.put("attachment", submission.getAttachment());
        map.put("gradedAt", submission.getGradedAt());
        map.put("contentLength", submission.getContent() != null ? submission.getContent().length() : 0);
        return map;
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            log.warn("[JSON] serialize failed: {}", e.getMessage());
            return null;
        }
    }
}
