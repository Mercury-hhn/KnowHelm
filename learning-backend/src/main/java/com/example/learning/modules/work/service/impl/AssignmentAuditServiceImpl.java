package com.example.learning.modules.work.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.CollectionUtils;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.profile.event.TeacherProfileRefreshEvent;
import com.example.learning.modules.profile.event.UserProfileRefreshEvent;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.AssignmentAudit;
import com.example.learning.modules.work.mapper.AssignmentAuditMapper;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.service.AssignmentAuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AssignmentAuditServiceImpl implements AssignmentAuditService {

    private final AssignmentAuditMapper assignmentAuditMapper;
    private final AssignmentMapper assignmentMapper;
    private final CourseMapper courseMapper;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional(propagation = Propagation.NESTED)
    public void record(AssignmentAudit audit) {
        if (audit == null) {
            return;
        }
        assignmentAuditMapper.insert(audit);
        log.debug("[AUDIT] assignment={} submission={} action={} operator={}",
            audit.getAssignmentId(), audit.getSubmissionId(), audit.getAction(), audit.getOperatorId());
        publishRefreshEvents(audit);
    }

    @Override
    public void recordBatch(List<AssignmentAudit> audits) {
        if (CollectionUtils.isEmpty(audits)) {
            return;
        }
        audits.forEach(this::record);
    }

    @Override
    public AssignmentAuditPage query(Long assignmentId, Long submissionId, Long operatorId, int page, int size) {
        int pageIndex = Math.max(page, 1);
        int pageSize = Math.max(Math.min(size, 100), 1);
        long offset = ((long) pageIndex - 1L) * pageSize;
        LambdaQueryWrapper<AssignmentAudit> baseWrapper = buildWrapper(assignmentId, submissionId, operatorId);
        long total = assignmentAuditMapper.selectCount(baseWrapper);
        if (total == 0) {
            return new AssignmentAuditPage(List.of(), 0, pageIndex, pageSize);
        }
        List<AssignmentAudit> records = assignmentAuditMapper.selectList(
            buildWrapper(assignmentId, submissionId, operatorId)
                .orderByDesc(AssignmentAudit::getCreatedAt)
                .last("LIMIT " + pageSize + " OFFSET " + offset)
        );
        return new AssignmentAuditPage(records, total, pageIndex, pageSize);
    }

    private LambdaQueryWrapper<AssignmentAudit> buildWrapper(Long assignmentId, Long submissionId, Long operatorId) {
        return new LambdaQueryWrapper<AssignmentAudit>()
            .eq(assignmentId != null, AssignmentAudit::getAssignmentId, assignmentId)
            .eq(submissionId != null, AssignmentAudit::getSubmissionId, submissionId)
            .eq(operatorId != null, AssignmentAudit::getOperatorId, operatorId);
    }

    private void publishRefreshEvents(AssignmentAudit audit) {
        if (eventPublisher == null || audit == null) {
            return;
        }
        Long operatorId = audit.getOperatorId();
        if (operatorId != null) {
            eventPublisher.publishEvent(new UserProfileRefreshEvent(operatorId));
        }
        Long teacherId = resolveTeacherId(audit);
        if (teacherId != null) {
            eventPublisher.publishEvent(new TeacherProfileRefreshEvent(teacherId));
        }
    }

    private Long resolveTeacherId(AssignmentAudit audit) {
        if (audit.getAssignmentId() == null) {
            return null;
        }
        Assignment assignment = assignmentMapper.selectById(audit.getAssignmentId());
        if (assignment == null || assignment.getCourseId() == null) {
            return null;
        }
        Course course = courseMapper.selectById(assignment.getCourseId());
        return course != null ? course.getTeacherId() : null;
    }
}
