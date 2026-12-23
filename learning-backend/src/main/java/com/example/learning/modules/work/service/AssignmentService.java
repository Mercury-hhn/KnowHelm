package com.example.learning.modules.work.service;

import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.Submission;

import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 作业服务门面：保持原有公开接口不变，内部委托给专项子服务处理，
 * 以降低单文件复杂度并提升可维护性。
 */
@Slf4j
@Service
public class AssignmentService {

    private final AssignmentCrudSubService crudSubService;
    private final AssignmentSubmissionSubService submissionSubService;
    private final AssignmentGradingSubService gradingSubService;
    private final AssignmentQuerySubService querySubService;
    private final AssignmentGuardSubService guardSubService;

    public AssignmentService(AssignmentCrudSubService crudSubService,
                             AssignmentSubmissionSubService submissionSubService,
                             AssignmentGradingSubService gradingSubService,
                             AssignmentQuerySubService querySubService,
                             AssignmentGuardSubService guardSubService) {
        this.crudSubService = crudSubService;
        this.submissionSubService = submissionSubService;
        this.gradingSubService = gradingSubService;
        this.querySubService = querySubService;
        this.guardSubService = guardSubService;
    }

    /**
     * 发布作业。
     */
    public Assignment create(Long teacherId, Assignment assignment) {
        return crudSubService.create(teacherId, false, assignment);
    }

    public Assignment create(Long operatorId, boolean isAdmin, Assignment assignment) {
        return crudSubService.create(operatorId, isAdmin, assignment);
    }

    /**
     * 更新作业。
     */
    public Assignment update(Long teacherId, Assignment updated) {
        return crudSubService.update(teacherId, false, updated);
    }

    public Assignment update(Long operatorId, boolean isAdmin, Assignment updated) {
        return crudSubService.update(operatorId, isAdmin, updated);
    }

    /**
     * 学生提交作业。
     */
    public Submission submit(Long assignmentId, Long userId, String content, String attachment) {
        return submissionSubService.submit(assignmentId, userId, content, attachment);
    }

    /**
     * 老师评分。
     */
    public Submission grade(Long operatorId, Long submissionId, Integer score, String comment, boolean aiUsed) {
        return gradingSubService.grade(operatorId, false, submissionId, score, comment, aiUsed);
    }

    public Submission grade(Long operatorId, boolean isAdmin, Long submissionId, Integer score, String comment, boolean aiUsed) {
        return gradingSubService.grade(operatorId, isAdmin, submissionId, score, comment, aiUsed);
    }

    public Submission gradeAi(Long operatorId, boolean isAdmin, AssignmentGradingSubService.GradeSnapshot expected,
                              Integer score, String comment) {
        return gradingSubService.gradeAi(operatorId, isAdmin, expected, score, comment);
    }

    /**
     * 删除作业及其提交记录。
     */
    public void delete(Long teacherId, Long assignmentId) {
        crudSubService.delete(teacherId, false, assignmentId);
    }

    public void delete(Long operatorId, boolean isAdmin, Long assignmentId) {
        crudSubService.delete(operatorId, isAdmin, assignmentId);
    }

    /**
     * 查询某作业的学生提交列表。
     */
    public List<Submission> listByAssignment(Long assignmentId) {
        return querySubService.listByAssignment(assignmentId);
    }

    /**
     * 教师端作业概览。
     */
    public List<TeacherAssignmentView> listTeachingAssignments(Long teacherId) {
        return querySubService.listTeachingAssignments(teacherId, false);
    }

    public List<TeacherAssignmentView> listTeachingAssignments(Long operatorId, boolean isAdmin) {
        return querySubService.listTeachingAssignments(operatorId, isAdmin);
    }

    /**
     * 学生端作业列表。
     */
    public List<StudentAssignmentView> listLearningAssignments(Long userId) {
        return querySubService.listLearningAssignments(userId);
    }

    /**
     * 教师端待批改提交列表。
     */
    public List<PendingSubmissionView> listPendingSubmissions(Long teacherId, int limit) {
        return gradingSubService.listPendingSubmissions(teacherId, false, limit);
    }

    public List<PendingSubmissionView> listPendingSubmissions(Long operatorId, boolean isAdmin, int limit) {
        return gradingSubService.listPendingSubmissions(operatorId, isAdmin, limit);
    }

    /**
     * 校验课程归属：仅课程教师可操作。
     */
    public void assertCourseOwnedBy(Long teacherId, Long courseId) {
        guardSubService.assertCourseOwnedBy(teacherId, courseId, false);
    }

    public void assertCourseOwnedBy(Long operatorId, Long courseId, boolean isAdmin) {
        guardSubService.assertCourseOwnedBy(operatorId, courseId, isAdmin);
    }

    /**
     * 校验作业归属：仅作业对应课程的教师可操作。
     */
    public Assignment assertAssignmentOwnedBy(Long teacherId, Long assignmentId) {
        return guardSubService.assertAssignmentOwnedBy(teacherId, assignmentId, false);
    }

    public Assignment assertAssignmentOwnedBy(Long operatorId, Long assignmentId, boolean isAdmin) {
        return guardSubService.assertAssignmentOwnedBy(operatorId, assignmentId, isAdmin);
    }

    /**
     * 校验提交归属：仅提交对应作业课程的教师可操作。
     */
    public Submission assertSubmissionOwnedBy(Long teacherId, Long submissionId) {
        return guardSubService.assertSubmissionOwnedBy(teacherId, submissionId, false);
    }

    public Submission assertSubmissionOwnedBy(Long operatorId, Long submissionId, boolean isAdmin) {
        return guardSubService.assertSubmissionOwnedBy(operatorId, submissionId, isAdmin);
    }

    /**
     * 加载作业。
     */
    public Assignment loadAssignment(Long assignmentId) {
        return guardSubService.loadAssignment(assignmentId);
    }

    public record TeacherAssignmentView(Assignment assignment,
                                        Course course,
                                        Classroom classroom,
                                        long submissionCount,
                                        long gradedCount) {
    }

    public record StudentAssignmentView(Assignment assignment,
                                        Course course,
                                        Classroom classroom,
                                        Submission submission) {
    }

    public record PendingSubmissionView(Long submissionId,
                                        Long assignmentId,
                                        String assignmentTitle,
                                        Long courseId,
                                        String courseTitle,
                                        Long studentId,
                                        LocalDateTime submittedAt) {
    }
}
