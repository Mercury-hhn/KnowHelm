package com.example.learning.modules.work.controller;

import com.example.learning.ai.AiService;
import com.example.learning.common.exception.BizException;
import com.example.learning.common.model.ApiResponse;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.model.AiGradeResultView;
import com.example.learning.modules.work.model.PendingSubmissionRowView;
import com.example.learning.modules.work.service.AssignmentService;
import com.example.learning.modules.work.service.AssignmentGradingSubService.GradeSnapshot;
import com.example.learning.modules.work.service.AssignmentService.StudentAssignmentView;
import com.example.learning.modules.work.service.AssignmentService.TeacherAssignmentView;
import com.example.learning.storage.FileStorageService;
import com.example.learning.common.util.SecurityUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 作业接口：覆盖布置、提交、批改以及 AI 辅助评分。
 */
@Slf4j
@RestController
@RequestMapping("/api")
public class AssignmentController {

    private final AssignmentService assignmentService;
    private final FileStorageService fileStorageService;
    private final AiService aiService;
    private final UserService userService;
    private final com.example.learning.modules.work.service.PlagiarismService plagiarismService;
    private final ApplicationEventPublisher eventPublisher;

    public AssignmentController(AssignmentService assignmentService,
                                FileStorageService fileStorageService,
                                AiService aiService,
                                UserService userService,
                                com.example.learning.modules.work.service.PlagiarismService plagiarismService,
                                ApplicationEventPublisher eventPublisher) {
        this.assignmentService = assignmentService;
        this.fileStorageService = fileStorageService;
        this.aiService = aiService;
        this.userService = userService;
        this.plagiarismService = plagiarismService;
        this.eventPublisher = eventPublisher;
    }


    /**
     * 教师/管理员布置作业。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/assignments")
    public ApiResponse<Assignment> create(@RequestBody Assignment assignment, Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        assignmentService.assertCourseOwnedBy(operatorId, assignment.getCourseId(), isAdmin);
        Assignment created = assignmentService.create(operatorId, isAdmin, assignment);
        log.info("[ASSIGN][CREATE] operator={} admin={} course={} assignment={}", operatorId, isAdmin, assignment.getCourseId(), created.getId());
        return ApiResponse.ok(created);
    }

    @PreAuthorize("hasAnyAuthority('STUDENT','TEACHER','ADMIN')")
    @GetMapping("/assignments/{id}")
    public ApiResponse<Assignment> detail(@PathVariable Long id, Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        if (isAdmin || SecurityUtils.hasAuthority(authentication, "TEACHER")) {
            return ApiResponse.ok(assignmentService.assertAssignmentOwnedBy(userId, id, isAdmin));
        }
        return assignmentService.listLearningAssignments(userId).stream()
            .map(StudentAssignmentView::assignment)
            .filter(item -> id.equals(item.getId()))
            .findFirst()
            .map(ApiResponse::ok)
            .orElseThrow(() -> new BizException(404, "作业不存在或无权访问"));
    }

    /**
     * 教师查重：获取作业的查重报告。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/assignments/{id}/plagiarism-report")
    public ApiResponse<java.util.List<java.util.Map<String, Object>>> plagiarismReport(@PathVariable Long id, Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        assignmentService.assertAssignmentOwnedBy(operatorId, id, isAdmin);
        return ApiResponse.ok(plagiarismService.getReport(id));
    }

    /**
     * 教师查重：全量重算某个作业的所有提交。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/assignments/{id}/plagiarism/recompute")
    public ApiResponse<java.util.Map<String, Object>> recomputePlagiarism(@PathVariable Long id, Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        assignmentService.assertAssignmentOwnedBy(operatorId, id, isAdmin);
        return ApiResponse.ok(plagiarismService.recomputeForAssignment(id));
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PutMapping("/assignments/{id}")
    public ApiResponse<Assignment> update(@PathVariable Long id,
                                          @RequestBody Assignment assignment,
                                          Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        assignment.setId(id);
        Assignment updated = assignmentService.update(operatorId, isAdmin, assignment);
        log.info("[ASSIGN][UPDATE] operator={} admin={} assignment={} course={}", operatorId, isAdmin, id, assignment.getCourseId());
        return ApiResponse.ok(updated);
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @DeleteMapping("/assignments/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id, Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        assignmentService.delete(operatorId, isAdmin, id);
        log.info("[ASSIGN][DELETE] operator={} admin={} assignment={}", operatorId, isAdmin, id);
        return ApiResponse.ok(null);
    }

    /**
     * 教师端查询作业列表。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/assignments/teaching")
    public ApiResponse<List<TeacherAssignmentResponse>> teaching(Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        List<TeacherAssignmentView> views = assignmentService.listTeachingAssignments(operatorId, isAdmin);
        List<TeacherAssignmentResponse> response = views.stream()
            .map(this::toTeacherResponse)
            .toList();
        log.info("[ASSIGN][LIST-TEACHING] operator={} admin={} count={}", operatorId, isAdmin, response.size());
        return ApiResponse.ok(response);
    }

    /**
     * 学生端获取需要提交/已提交的作业列表。
     */
    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/assignments/learning")
    public ApiResponse<List<StudentAssignmentResponse>> learning(Authentication authentication) {
        Long userId = SecurityUtils.currentUserId(authentication);
        List<StudentAssignmentView> views = assignmentService.listLearningAssignments(userId);
        List<StudentAssignmentResponse> response = views.stream()
            .map(this::toStudentResponse)
            .toList();
        log.info("[ASSIGN][LIST-LEARNING] user={} count={}", userId, response.size());
        return ApiResponse.ok(response);
    }

    /**
     * 学生提交作业，支持文本与附件。
     * 修复BUG-02: 文件上传事务边界问题 - 使用事务监听器确保文件清理的原子性。
     */
    @PreAuthorize("hasAuthority('STUDENT')")
    @PostMapping("/submissions")
    @Transactional
    public ApiResponse<Submission> submit(@RequestParam Long assignmentId,
                                          @RequestParam(required = false) String content,
                                          @RequestParam(required = false) MultipartFile attachment,
                                          Authentication authentication) {
        String attachmentUrl = null;
        if (attachment != null && !attachment.isEmpty()) {
            attachmentUrl = FileStorageService.withNamespace("submissions", () -> fileStorageService.store(attachment)).url();
        }
        Long studentId = SecurityUtils.currentUserId(authentication);
        Submission submission;
        try {
            submission = assignmentService.submit(assignmentId, studentId, content, attachmentUrl);
        } catch (RuntimeException ex) {
            // 发布回滚事件，让TransactionalEventListener在事务回滚时清理文件
            if (attachmentUrl != null) {
                eventPublisher.publishEvent(
                    new com.example.learning.storage.FileTransactionCleanupListener.FileUploadRollbackEvent(
                        List.of(attachmentUrl),
                        "Assignment submission failed: " + ex.getMessage()
                    )
                );
            }
            throw ex;
        }
        log.info("[ASSIGN][SUBMIT] student={} assignment={} submission={} hasAttachment={}",
            studentId, assignmentId, submission.getId(), attachmentUrl != null);
        return ApiResponse.ok(submission);
    }

    /**
     * 教师手动评分。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PutMapping("/submissions/{id}/score")
    public ApiResponse<Void> grade(@PathVariable Long id, @RequestBody Map<String, Object> body, Authentication authentication) {
        Object rawScore = body.get("score");
        if (!(rawScore instanceof Number) || rawScore instanceof Float || rawScore instanceof Double) {
            throw new BizException(400, "请提供分数");
        }
        int score;
        try {
            score = new BigDecimal(rawScore.toString()).intValueExact();
        } catch (ArithmeticException | NumberFormatException invalid) {
            throw new BizException(400, "分数必须为整数");
        }
        if (score < 0 || score > 100) {
            throw new BizException(400, "分数必须在0到100之间");
        }
        Object rawComment = body.get("comment");
        if (rawComment != null && !(rawComment instanceof String)) {
            throw new BizException(400, "批改反馈必须为文本");
        }
        String comment = (String) rawComment;
        if (comment != null && comment.length() > 1000) {
            throw new BizException(400, "批改反馈不能超过1000字");
        }
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        Submission updated = assignmentService.grade(operatorId, isAdmin, id, score, comment, false);
        log.info("[ASSIGN][GRADE] operator={} admin={} submission={} score={} gradedAt={}", operatorId, isAdmin, id, score, updated.getGradedAt());
        return ApiResponse.ok(null);
    }

    /**
     * AI 自动评分，可选 rubric。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @PostMapping("/ai/grade")
    public ApiResponse<AiGradeResultView> aiGrade(@Valid @RequestBody AiGradeRequest req, Authentication authentication) {
        if (req.maxScore() < 1 || req.maxScore() > 100) {
            throw new BizException(400, "满分必须在1到100之间");
        }
        // SECURITY-06: Validate rubric length to prevent DoS and prompt injection
        if (req.rubric() != null && req.rubric().length() > 2000) {
            throw new BizException(400, "评分标准不能超过2000字符");
        }
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        Assignment assignment = assignmentService.assertAssignmentOwnedBy(operatorId, req.assignmentId(), isAdmin);
        Submission submission = assignmentService.assertSubmissionOwnedBy(operatorId, req.submissionId(), isAdmin);
        if (!assignment.getId().equals(submission.getAssignmentId())) {
            throw new BizException(400, "提交记录不属于该作业");
        }
        if (!req.userId().equals(submission.getUserId())) {
            throw new BizException(400, "提交记录与学生不匹配");
        }
        String gradingContent = trimToNull(submission.getContent());
        if (gradingContent == null) {
            throw new BizException(400, "提交内容不能为空");
        }
        // SECURITY-06: Validate content length to prevent DoS
        if (gradingContent.length() > 10000) {
            throw new BizException(400, "提交内容过长，无法自动评分");
        }
        var snapshot = GradeSnapshot.from(submission);
        AiService.GradeResult result = aiService.grade(gradingContent, req.rubric(), req.maxScore());
        assignmentService.gradeAi(operatorId, isAdmin, snapshot, result.score(), result.comment());
        log.info("[ASSIGN][AI-GRADE] operator={} admin={} assignment={} submission={} student={} score={}",
            operatorId, isAdmin, assignment.getId(), submission.getId(), req.userId(), result.score());
        return ApiResponse.ok(new AiGradeResultView(result.score(), result.comment()));
    }

    /**
     * 教师导出作业成绩 Excel。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/assignments/{id}/submissions/export")
    public ResponseEntity<ByteArrayResource> exportSubmissions(@PathVariable Long id, Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        assignmentService.assertAssignmentOwnedBy(operatorId, id, isAdmin);
        List<Submission> submissions = assignmentService.listByAssignment(id);

        Set<Long> userIds = submissions.stream().map(Submission::getUserId)
            .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<Long, User> userMap = userService.findByIds(userIds).stream()
            .collect(Collectors.toMap(User::getId, u -> u));

        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("成绩");
            Row header = sheet.createRow(0);
            String[] cols = {"提交ID", "学生ID", "学生姓名", "提交内容(摘要)", "分数", "AI评语", "提交时间", "批改时间"};
            for (int i = 0; i < cols.length; i++) {
                header.createCell(i).setCellValue(cols[i]);
            }
            for (int i = 0; i < submissions.size(); i++) {
                Submission s = submissions.get(i);
                Row row = sheet.createRow(i + 1);
                User u = userMap.get(s.getUserId());
                String name = u != null ? (u.getNickname() != null ? u.getNickname() : u.getUsername()) : "";
                String content = s.getContent() != null && s.getContent().length() > 50
                    ? s.getContent().substring(0, 50) + "..." : (s.getContent() != null ? s.getContent() : "");
                row.createCell(0).setCellValue(s.getId() != null ? s.getId() : 0);
                row.createCell(1).setCellValue(s.getUserId() != null ? s.getUserId() : 0);
                row.createCell(2).setCellValue(name);
                row.createCell(3).setCellValue(content);
                row.createCell(4).setCellValue(s.getScore() != null ? s.getScore() : -1);
                row.createCell(5).setCellValue(s.getAiComment() != null ? s.getAiComment() : "");
                row.createCell(6).setCellValue(s.getCreatedAt() != null ? s.getCreatedAt().toString() : "");
                row.createCell(7).setCellValue(s.getGradedAt() != null ? s.getGradedAt().toString() : "");
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            byte[] bytes = out.toByteArray();
            return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"grades-" + id + ".xlsx\"")
                .body(new ByteArrayResource(bytes));
        } catch (Exception ex) {
            throw new BizException(500, "导出失败: " + ex.getMessage());
        }
    }

    /**
     * 教师查看作业提交列表。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/assignments/{id}/submissions")
    public ApiResponse<List<Submission>> list(@PathVariable Long id, Authentication authentication) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        assignmentService.assertAssignmentOwnedBy(operatorId, id, isAdmin);
        List<Submission> submissions = assignmentService.listByAssignment(id);
        log.info("[ASSIGN][LIST-SUBMISSIONS] operator={} admin={} assignment={} count={}", operatorId, isAdmin, id, submissions.size());
        return ApiResponse.ok(submissions);
    }

    /**
     * 教师端待批改提交（用于工作台概览）。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/submissions/pending")
    public ApiResponse<List<PendingSubmissionRowView>> pendingSubmissions(
        @RequestParam(defaultValue = "20") int size,
        Authentication authentication
    ) {
        Long operatorId = SecurityUtils.currentUserId(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        List<AssignmentService.PendingSubmissionView> pending = assignmentService.listPendingSubmissions(operatorId, isAdmin, size);
        Set<Long> userIds = pending.stream()
            .map(AssignmentService.PendingSubmissionView::studentId)
            .filter(java.util.Objects::nonNull)
            .collect(Collectors.toSet());
        Map<Long, User> userMap = userService.findByIds(userIds).stream()
            .collect(Collectors.toMap(User::getId, user -> user));
        return ApiResponse.ok(pending.stream().map(item -> {
            User user = userMap.get(item.studentId());
            return new PendingSubmissionRowView(
                item.submissionId(),
                item.submissionId(),
                item.assignmentId(),
                item.assignmentTitle(),
                item.courseId(),
                item.courseTitle(),
                item.studentId(),
                resolveUserName(user, item.studentId()),
                item.submittedAt()
            );
        }).toList());
    }

    private TeacherAssignmentResponse toTeacherResponse(TeacherAssignmentView view) {
        Assignment assignment = view.assignment();
        Course course = view.course();
        Classroom classroom = view.classroom();
        long ungraded = Math.max(0, view.submissionCount() - view.gradedCount());
        return new TeacherAssignmentResponse(
            assignment.getId(),
            assignment.getTitle(),
            assignment.getDescription(),
            assignment.getCourseId(),
            course != null ? course.getTitle() : null,
            assignment.getClassId(),
            classroom != null ? classroom.getName() : null,
            assignment.getDeadline(),
            assignment.getCreatedAt(),
            view.submissionCount(),
            view.gradedCount(),
            ungraded
        );
    }

    private StudentAssignmentResponse toStudentResponse(StudentAssignmentView view) {
        Assignment assignment = view.assignment();
        Course course = view.course();
        Classroom classroom = view.classroom();
        Submission submission = view.submission();
        boolean submitted = submission != null && (submission.getContent() != null || submission.getAttachment() != null);
        boolean graded = submission != null && submission.getScore() != null;
        return new StudentAssignmentResponse(
            assignment.getId(),
            assignment.getTitle(),
            assignment.getDescription(),
            assignment.getCourseId(),
            course != null ? course.getTitle() : null,
            assignment.getClassId(),
            classroom != null ? classroom.getName() : null,
            assignment.getDeadline(),
            submitted,
            graded,
            submission != null ? submission.getScore() : null,
            submission != null ? submission.getAiComment() : null,
            submission != null ? submission.getGradedAt() : null,
            submission != null ? submission.getId() : null,
            submission != null ? submission.getContent() : null,
            submission != null ? submission.getAttachment() : null
        );
    }

    /**
     * AI 批改请求参数。
     */
    public record AiGradeRequest(@NotNull Long assignmentId,
                                  @NotNull Long userId,
                                  String content,
                                  Long submissionId,
                                  String rubric,
                                  int maxScore) {
    }

    private String trimToNull(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return value.trim();
    }

    /**
     * 教师作业列表响应。
     */
    public record TeacherAssignmentResponse(Long id,
                                            String title,
                                            String description,
                                            Long courseId,
                                            String courseTitle,
                                            Long classId,
                                            String className,
                                            LocalDateTime deadline,
                                            LocalDateTime createdAt,
                                            long submissionCount,
                                            long gradedCount,
                                            long ungradedCount) {
    }

    /**
     * 学生作业列表响应。
     */
    public record StudentAssignmentResponse(Long id,
                                            String title,
                                            String description,
                                            Long courseId,
                                            String courseTitle,
                                            Long classId,
                                            String className,
                                            LocalDateTime deadline,
                                            boolean submitted,
                                            boolean graded,
                                            Integer score,
                                            String aiComment,
                                            LocalDateTime gradedAt,
                                            Long submissionId,
                                            String content,
                                            String attachment) {
    }

    private String resolveUserName(User user, Long fallbackId) {
        if (user == null) {
            return fallbackId == null ? "学生" : "学生#" + fallbackId;
        }
        if (user.getNickname() != null && !user.getNickname().isBlank()) {
            return user.getNickname();
        }
        if (user.getUsername() != null && !user.getUsername().isBlank()) {
            return user.getUsername();
        }
        return user.getId() == null ? "学生" : "学生#" + user.getId();
    }
}
