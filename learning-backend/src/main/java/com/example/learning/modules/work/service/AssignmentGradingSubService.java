package com.example.learning.modules.work.service;
import lombok.Data;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.notification.NotificationMessage;
import com.example.learning.modules.notification.NotificationService;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 作业批改子服务：处理教师评分与待批改列表。
 */
@Service
public class AssignmentGradingSubService {

    private final SubmissionMapper submissionMapper;
    private final AssignmentMapper assignmentMapper;
    private final CourseMapper courseMapper;
    private final AssignmentGuardSubService guardSubService;
    private final AssignmentEventSubService eventSubService;
    private final NotificationService notificationService;

    public AssignmentGradingSubService(SubmissionMapper submissionMapper,
                                       AssignmentMapper assignmentMapper,
                                       CourseMapper courseMapper,
                                       AssignmentGuardSubService guardSubService,
                                       AssignmentEventSubService eventSubService,
                                       NotificationService notificationService) {
        this.submissionMapper = submissionMapper;
        this.assignmentMapper = assignmentMapper;
        this.courseMapper = courseMapper;
        this.guardSubService = guardSubService;
        this.eventSubService = eventSubService;
        this.notificationService = notificationService;
    }

    /**
     * 老师评分。
     */
    @Transactional
    public Submission grade(Long operatorId, boolean isAdmin, Long submissionId, Integer score, String comment, boolean aiUsed) {
        return gradeCurrent(operatorId, isAdmin, submissionId, score, comment, aiUsed, null);
    }

    @Transactional
    public Submission gradeAi(Long operatorId, boolean isAdmin, GradeSnapshot expected, Integer score, String comment) {
        Objects.requireNonNull(expected, "AI grading requires a submission snapshot");
        return gradeCurrent(operatorId, isAdmin, expected.id(), score, comment, true, expected);
    }

    private Submission gradeCurrent(Long operatorId, boolean isAdmin, Long submissionId, Integer score,
                                    String comment, boolean aiUsed, GradeSnapshot expected) {
        validateScore(score);
        validateComment(comment);

        // SECURITY-04 FIX: Lock submission FIRST, then verify authorization on locked data
        Submission submission = submissionMapper.lockById(submissionId);
        if (submission == null) {
            throw new BizException(404, "提交记录不存在");
        }

        // Now verify authorization on the locked submission data
        // This prevents TOCTOU where assignmentId could change between check and lock
        Assignment assignment = guardSubService.assertAssignmentOwnedBy(operatorId, submission.getAssignmentId(), isAdmin);

        // P1-11 FIX: Validate deadline consistency - allow grading after deadline
        // Only check if submission was made before deadline (already validated on submit)
        // Teachers can grade submissions even after deadline passes

        if (expected != null && !expected.equals(GradeSnapshot.from(submission))) {
            throw new BizException(409, "提交内容或评分已变化，请刷新后重新进行AI评分");
        }
        Submission beforeSnapshot = shallowCopy(submission);
        submission.setScore(score);
        submission.setAiComment(comment);
        submission.setGradedAt(LocalDateTime.now());
        if (submissionMapper.updateGrade(submission) != 1) {
            throw new BizException(409, "提交记录已变化，请刷新后重试");
        }

        String action = aiUsed ? "GRADE_AI" : "GRADE_MANUAL";
        eventSubService.recordAudit(
            assignment,
            beforeSnapshot,
            submission,
            operatorId,
            action,
            aiUsed,
            comment,
            aiUsed ? "AI" : "MANUAL"
        );

        String summary = aiUsed
            ? String.format("AI 自动评分：得分 %s", score == null ? "--" : score)
            : String.format("教师评分：得分 %s", score == null ? "--" : score);
        eventSubService.logAssignmentActivity(
            assignment,
            operatorId,
            aiUsed ? "SUBMISSION_AI_GRADED" : "SUBMISSION_GRADED",
            summary,
            Map.of(
                "submissionId", submissionId,
                "score", score,
                "aiUsed", aiUsed
            ),
            2,
            submission.getGradedAt()
        );

        // 推送成绩通知给学生
        String assignmentTitle = assignment != null ? assignment.getTitle() : "作业";
        NotificationMessage gradeMsg = NotificationMessage.grade(
            submissionId,
            assignmentTitle,
            score
        );
        notificationService.pushToUser(submission.getUserId(), gradeMsg);

        return submission;
    }

    public record GradeSnapshot(Long id, Long assignmentId, Long userId, String content, String attachment,
                                Integer score, String comment, LocalDateTime gradedAt) {
        public static GradeSnapshot from(Submission submission) {
            return new GradeSnapshot(submission.getId(), submission.getAssignmentId(), submission.getUserId(),
                submission.getContent(), submission.getAttachment(), submission.getScore(),
                submission.getAiComment(), submission.getGradedAt());
        }
    }

    private void validateScore(Integer score) {
        if (score == null) {
            throw new BizException(400, "请提供分数");
        }
        if (score < 0 || score > 100) {
            throw new BizException(400, "分数必须在0到100之间");
        }
    }

    private void validateComment(String comment) {
        if (comment != null && comment.length() > 1000) {
            throw new BizException(400, "批改反馈不能超过1000字");
        }
    }

    /**
     * 教师端待批改提交列表。
     */
    public List<AssignmentService.PendingSubmissionView> listPendingSubmissions(Long teacherId, boolean isAdmin, int limit) {
        List<Course> courses = isAdmin
            ? courseMapper.selectList(new LambdaQueryWrapper<Course>())
            : courseMapper.selectList(new LambdaQueryWrapper<Course>()
                .eq(Course::getTeacherId, teacherId));
        if (courses.isEmpty()) {
            return List.of();
        }
        Set<Long> courseIds = courses.stream().map(Course::getId).collect(Collectors.toSet());
        Map<Long, Course> courseMap = courses.stream().collect(Collectors.toMap(Course::getId, course -> course));

        List<Assignment> assignments = assignmentMapper.selectList(new LambdaQueryWrapper<Assignment>()
            .in(Assignment::getCourseId, courseIds));
        if (assignments.isEmpty()) {
            return List.of();
        }
        Map<Long, Assignment> assignmentMap = assignments.stream()
            .filter(item -> item.getId() != null)
            .collect(Collectors.toMap(Assignment::getId, item -> item));

        List<Submission> pending = submissionMapper.selectList(new LambdaQueryWrapper<Submission>()
            .in(Submission::getAssignmentId, assignmentMap.keySet())
            .isNull(Submission::getScore)
            .orderByDesc(Submission::getCreatedAt));

        return pending.stream()
            .filter(item -> item.getContent() != null || item.getAttachment() != null)
            .limit(Math.max(1, limit))
            .map(item -> {
                Assignment assignment = assignmentMap.get(item.getAssignmentId());
                Course course = assignment != null ? courseMap.get(assignment.getCourseId()) : null;
                return new AssignmentService.PendingSubmissionView(
                    item.getId(),
                    item.getAssignmentId(),
                    assignment != null ? assignment.getTitle() : null,
                    assignment != null ? assignment.getCourseId() : null,
                    course != null ? course.getTitle() : null,
                    item.getUserId(),
                    item.getCreatedAt()
                );
            })
            .toList();
    }

    private Submission shallowCopy(Submission source) {
        if (source == null) {
            return null;
        }
        Submission copy = new Submission();
        copy.setId(source.getId());
        copy.setAssignmentId(source.getAssignmentId());
        copy.setUserId(source.getUserId());
        copy.setContent(source.getContent());
        copy.setAttachment(source.getAttachment());
        copy.setScore(source.getScore());
        copy.setAiComment(source.getAiComment());
        copy.setCreatedAt(source.getCreatedAt());
        copy.setGradedAt(source.getGradedAt());
        return copy;
    }
}
