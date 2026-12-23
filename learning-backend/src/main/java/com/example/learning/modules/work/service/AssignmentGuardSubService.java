package com.example.learning.modules.work.service;
import lombok.Data;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import org.springframework.stereotype.Service;

import java.util.Objects;

/**
 * 作业权限校验子服务：集中处理课程/作业/提交的归属校验与加载逻辑。
 */
@Service
public class AssignmentGuardSubService {

    private final AssignmentMapper assignmentMapper;
    private final SubmissionMapper submissionMapper;
    private final CourseMapper courseMapper;

    public AssignmentGuardSubService(AssignmentMapper assignmentMapper,
                                     SubmissionMapper submissionMapper,
                                     CourseMapper courseMapper) {
        this.assignmentMapper = assignmentMapper;
        this.submissionMapper = submissionMapper;
        this.courseMapper = courseMapper;
    }

    /**
     * 校验课程归属：仅课程教师可操作。
     */
    public void assertCourseOwnedBy(Long teacherId, Long courseId) {
        assertCourseOwnedBy(teacherId, courseId, false);
    }

    public void assertCourseOwnedBy(Long operatorId, Long courseId, boolean isAdmin) {
        if (courseId == null) {
            throw new BizException(400, "课程 ID 不能为空");
        }
        Course course = courseMapper.selectById(courseId);
        if (course == null) {
            throw new BizException(404, "课程不存在");
        }
        if (!isAdmin && !Objects.equals(course.getTeacherId(), operatorId)) {
            throw new BizException(403, "无权操作该课程");
        }
    }

    /**
     * 加载作业。
     */
    public Assignment loadAssignment(Long assignmentId) {
        if (assignmentId == null) {
            throw new BizException(400, "作业 ID 不能为空");
        }
        Assignment assignment = assignmentMapper.selectById(assignmentId);
        if (assignment == null) {
            throw new BizException(404, "作业不存在");
        }
        return assignment;
    }

    /**
     * 校验作业归属：仅作业对应课程的教师可操作。
     */
    public Assignment assertAssignmentOwnedBy(Long teacherId, Long assignmentId) {
        return assertAssignmentOwnedBy(teacherId, assignmentId, false);
    }

    public Assignment assertAssignmentOwnedBy(Long operatorId, Long assignmentId, boolean isAdmin) {
        Assignment assignment = loadAssignment(assignmentId);
        assertCourseOwnedBy(operatorId, assignment.getCourseId(), isAdmin);
        return assignment;
    }

    /**
     * 校验提交归属：仅提交对应作业课程的教师可操作。
     */
    public Submission assertSubmissionOwnedBy(Long teacherId, Long submissionId) {
        return assertSubmissionOwnedBy(teacherId, submissionId, false);
    }

    public Submission assertSubmissionOwnedBy(Long operatorId, Long submissionId, boolean isAdmin) {
        if (submissionId == null) {
            throw new BizException(400, "提交 ID 不能为空");
        }
        Submission submission = submissionMapper.selectById(submissionId);
        if (submission == null) {
            throw new BizException(404, "提交记录不存在");
        }
        assertAssignmentOwnedBy(operatorId, submission.getAssignmentId(), isAdmin);
        return submission;
    }
}
