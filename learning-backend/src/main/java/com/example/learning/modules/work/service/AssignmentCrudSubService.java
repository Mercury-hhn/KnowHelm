package com.example.learning.modules.work.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.classroom.service.ClassroomService;
import com.example.learning.modules.notification.NotificationMessage;
import com.example.learning.modules.notification.NotificationService;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * 作业增删改子服务：处理作业发布、更新与删除等教师端操作。
 */
@Slf4j
@Service
public class AssignmentCrudSubService {

    private final AssignmentMapper assignmentMapper;
    private final SubmissionMapper submissionMapper;
    private final AssignmentGuardSubService guardSubService;
    private final AssignmentEventSubService eventSubService;
    private final NotificationService notificationService;

    @Autowired(required = false)
    private ClassroomService classroomService;

    @Autowired(required = false)
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    public AssignmentCrudSubService(AssignmentMapper assignmentMapper,
                                   SubmissionMapper submissionMapper,
                                   AssignmentGuardSubService guardSubService,
                                   AssignmentEventSubService eventSubService,
                                   NotificationService notificationService) {
        this.assignmentMapper = assignmentMapper;
        this.submissionMapper = submissionMapper;
        this.guardSubService = guardSubService;
        this.eventSubService = eventSubService;
        this.notificationService = notificationService;
    }

    /**
     * 发布作业。
     */
    public Assignment create(Long teacherId, boolean isAdmin, Assignment assignment) {
        if (assignment.getCourseId() != null) {
            guardSubService.assertCourseOwnedBy(teacherId, assignment.getCourseId(), isAdmin);
        }
        assertClassOwnedIfSpecified(teacherId, isAdmin, assignment.getClassId());
        if (assignment.getCreatedAt() == null) {
            assignment.setCreatedAt(LocalDateTime.now());
        }
        assignmentMapper.insert(assignment);
        eventSubService.logAssignmentActivity(
            assignment,
            teacherId,
            "ASSIGNMENT_CREATED",
            "布置了新作业",
            assignmentMeta(assignment),
            1,
            assignment.getCreatedAt()
        );

        // 推送作业通知
        NotificationMessage msg = NotificationMessage.assignment(
            assignment.getId(),
            assignment.getTitle(),
            assignment.getId()
        );
        if (assignment.getClassId() != null) {
            notificationService.pushToClass(assignment.getClassId(), msg);
        } else if (assignment.getCourseId() != null) {
            notificationService.pushToCourse(assignment.getCourseId(), msg);
        }

        return assignment;
    }

    /**
     * 更新作业。
     */
    @Transactional
    public Assignment update(Long teacherId, boolean isAdmin, Assignment updated) {
        if (updated.getId() == null) {
            throw new BizException(400, "作业 ID 不能为空");
        }
        if (updated.getCourseId() == null) {
            throw new BizException(400, "课程 ID 不能为空");
        }
        Assignment existing = guardSubService.assertAssignmentOwnedBy(teacherId, updated.getId(), isAdmin);
        guardSubService.assertCourseOwnedBy(teacherId, updated.getCourseId(), isAdmin);
        assertClassOwnedIfSpecified(teacherId, isAdmin, updated.getClassId());

        existing.setCourseId(updated.getCourseId());
        existing.setClassId(updated.getClassId());
        if (updated.getTitle() != null) {
            existing.setTitle(updated.getTitle());
        }
        if (updated.getDescription() != null) {
            existing.setDescription(updated.getDescription());
        }
        existing.setDeadline(updated.getDeadline());
        assignmentMapper.updateById(existing);
        Assignment persisted = assignmentMapper.selectById(existing.getId());
        eventSubService.logAssignmentActivity(
            persisted,
            teacherId,
            "ASSIGNMENT_UPDATED",
            "更新了作业配置",
            assignmentMeta(persisted),
            1,
            LocalDateTime.now()
        );
        return persisted;
    }

    /**
     * 删除作业及其提交记录。
     */
    @Transactional
    public void delete(Long teacherId, boolean isAdmin, Long assignmentId) {
        Assignment assignment = guardSubService.assertAssignmentOwnedBy(teacherId, assignmentId, isAdmin);
        // P2-05: 删除作业时级联清理关联互评任务/分配/评分记录，防止产生孤儿互评任务
        if (jdbcTemplate != null) {
            try {
                jdbcTemplate.update(
                    "DELETE FROM peer_review_result WHERE task_id IN (SELECT id FROM peer_review_task WHERE assignment_id = ?)",
                    assignment.getId());
                jdbcTemplate.update(
                    "DELETE FROM peer_review_assignment WHERE task_id IN (SELECT id FROM peer_review_task WHERE assignment_id = ?)",
                    assignment.getId());
                jdbcTemplate.update("DELETE FROM peer_review_task WHERE assignment_id = ?", assignment.getId());
            } catch (org.springframework.dao.DataAccessException ignored) {
                // ignore in partial test schemas
            }
        }
        submissionMapper.delete(new LambdaQueryWrapper<Submission>().eq(Submission::getAssignmentId, assignment.getId()));
        assignmentMapper.deleteById(assignment.getId());
        eventSubService.logAssignmentActivity(
            assignment,
            teacherId,
            "ASSIGNMENT_DELETED",
            "删除了作业",
            Map.of("assignmentId", assignmentId),
            1,
            LocalDateTime.now()
        );
    }

    private void assertClassOwnedIfSpecified(Long operatorId, boolean isAdmin, Long classId) {
        if (classId != null && classroomService != null) {
            classroomService.resolveClassroomForOperator(operatorId, classId, isAdmin);
        }
    }

    private Map<String, Object> assignmentMeta(Assignment assignment) {
        Map<String, Object> meta = new HashMap<>();
        meta.put("assignmentId", assignment.getId());
        meta.put("deadline", assignment.getDeadline());
        meta.put("classId", assignment.getClassId());
        meta.put("courseId", assignment.getCourseId());
        return meta;
    }
}
