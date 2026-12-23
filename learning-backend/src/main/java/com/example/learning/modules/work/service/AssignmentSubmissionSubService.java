package com.example.learning.modules.work.service;
import lombok.Data;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.achievement.service.AchievementService;
import com.example.learning.modules.classroom.entity.ClassMember;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import com.example.learning.storage.DocumentFileCleanupService;
import com.example.learning.storage.FileStorageService;
import com.example.learning.storage.FileReferenceLockService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 作业提交子服务：处理学生提交/改提作业逻辑。
 */
@Service
public class AssignmentSubmissionSubService {

    private final AssignmentMapper assignmentMapper;
    private final SubmissionMapper submissionMapper;
    private final ClassMemberMapper classMemberMapper;
    private final EnrollMapper enrollMapper;
    private final AssignmentEventSubService eventSubService;
    private final ObjectProvider<AchievementService> achievementServiceProvider;
    private final ObjectProvider<com.example.learning.modules.work.service.PlagiarismService> plagiarismServiceProvider;
    private final DocumentFileCleanupService fileCleanup;
    private final FileStorageService storage;
    @Autowired(required = false)
    private FileReferenceLockService referenceLocks;

    @Autowired(required = false)
    private com.example.learning.modules.course.mapper.CourseMapper courseMapper;

    @Autowired(required = false)
    private com.example.learning.modules.peer.mapper.PeerReviewTaskMapper peerReviewTaskMapper;

    public AssignmentSubmissionSubService(AssignmentMapper assignmentMapper,
                                          SubmissionMapper submissionMapper,
                                          ClassMemberMapper classMemberMapper,
                                          EnrollMapper enrollMapper,
                                          AssignmentEventSubService eventSubService,
                                          ObjectProvider<AchievementService> achievementServiceProvider,
                                          ObjectProvider<com.example.learning.modules.work.service.PlagiarismService> plagiarismServiceProvider,
                                          DocumentFileCleanupService fileCleanup,
                                          FileStorageService storage) {
        this.assignmentMapper = assignmentMapper;
        this.submissionMapper = submissionMapper;
        this.classMemberMapper = classMemberMapper;
        this.enrollMapper = enrollMapper;
        this.eventSubService = eventSubService;
        this.achievementServiceProvider = achievementServiceProvider;
        this.plagiarismServiceProvider = plagiarismServiceProvider;
        this.fileCleanup = fileCleanup;
        this.storage = storage;
    }

    /**
     * 学生提交作业。
     */
    @Transactional
    public Submission submit(Long assignmentId, Long userId, String content, String attachment) {
        if ((content == null || content.isBlank()) && (attachment == null || attachment.isBlank())) {
            throw new BizException(400, "提交内容不能为空");
        }
        // Lock the parent too: an absent submission cannot be protected by a row lock.
        Assignment assignment = assignmentMapper.lockById(assignmentId);
        if (assignment == null) {
            throw new BizException(404, "作业不存在");
        }

        // FUNC-002 FIX: 检查作业截止时间
        LocalDateTime now = LocalDateTime.now();
        if (assignment.getDeadline() != null && now.isAfter(assignment.getDeadline())) {
            throw new BizException(400, "作业已截止，无法提交");
        }

        // P1-07: 课程未发布或已下架时禁止学生继续提交作业
        if (assignment.getCourseId() != null && courseMapper != null) {
            com.example.learning.modules.course.entity.Course course = courseMapper.selectById(assignment.getCourseId());
            if (course == null || !Integer.valueOf(1).equals(course.getStatus())) {
                throw new BizException(403, "课程未发布或已下架，无法提交作业");
            }
        }

        if (assignment.getClassId() != null) {
            Long count = classMemberMapper.selectCount(new LambdaQueryWrapper<ClassMember>()
                .eq(ClassMember::getClassId, assignment.getClassId())
                .eq(ClassMember::getUserId, userId));
            if (count == null || count == 0) {
                throw new BizException(403, "请先加入对应班级后再提交作业");
            }
        } else if (assignment.getCourseId() != null) {
            Long count = enrollMapper.selectCount(new LambdaQueryWrapper<Enroll>()
                .eq(Enroll::getCourseId, assignment.getCourseId())
                .eq(Enroll::getUserId, userId));
            if (count == null || count == 0) {
                throw new BizException(403, "请先加入课程后再提交作业");
            }
        }

        // P2-04: 作业一旦开启互评，禁止后续新提交或覆盖修改，确保所有已提交作业一致纳入互评池
        if (peerReviewTaskMapper != null) {
            Long peerTaskCount = peerReviewTaskMapper.selectCount(
                new LambdaQueryWrapper<com.example.learning.modules.peer.entity.PeerReviewTask>()
                    .eq(com.example.learning.modules.peer.entity.PeerReviewTask::getAssignmentId, assignmentId)
            );
            if (peerTaskCount != null && peerTaskCount > 0) {
                throw new BizException(409, "作业已开启互评，不再接受新的提交或修改");
            }
        }

        Submission existing = submissionMapper.lockOwned(assignmentId, userId);

        // P0-05: 已批改作业进入终态，禁止学生重新提交覆盖评分与评语
        if (existing != null && (existing.getGradedAt() != null || existing.getScore() != null)) {
            throw new BizException(409, "作业已批改，无法重新提交");
        }

        // setup() takes the same assignment lock before allocating reviewers.
        // Use persisted review references instead of a duplicate submission status:
        // changing reviewed contents would invalidate both pending and saved reviews.
        if (existing != null && submissionMapper.hasPeerReviewReferences(existing.getId())) {
            throw new BizException(409, "作业已进入互评，无法修改");
        }

        Submission beforeSnapshot = existing != null ? shallowCopy(existing) : null;
        Submission submission = existing != null ? existing : new Submission();
        if (existing == null) {
            submission.setAssignmentId(assignmentId);
            submission.setUserId(userId);
            submission.setCreatedAt(LocalDateTime.now());
        }

        submission.setContent(content);
        if (attachment != null) {
            submission.setAttachment(attachment);
        }
        submission.setGradedAt(null);
        submission.setScore(null);
        submission.setAiComment(null);

        if (referenceLocks != null) {
            referenceLocks.lockReferences(
                beforeSnapshot == null ? null : beforeSnapshot.getAttachment(),
                attachment
            );
        }

        if (submission.getId() == null) {
            if (submissionMapper.insert(submission) != 1) {
                throw new BizException(409, "提交记录未保存，请重试");
            }
        } else {
            if (submissionMapper.updateSubmission(submission) != 1) {
                throw new BizException(409, "提交记录已变化，请刷新后重试");
            }
        }

        String replacedAttachment = beforeSnapshot == null ? null : beforeSnapshot.getAttachment();
        if (replacedAttachment != null && !replacedAttachment.isBlank()
            && attachment != null && !replacedAttachment.equals(attachment)) {
            storage.resolveOwnedRelativePathFromUrl(replacedAttachment).ifPresent(fileCleanup::enqueueAfterCommit);
        }

        String action = beforeSnapshot == null ? "SUBMIT" : "RESUBMIT";
        eventSubService.recordAudit(
            assignment,
            beforeSnapshot,
            submission,
            userId,
            action,
            false,
            "学生提交作业",
            "STUDENT"
        );

        String activityType = beforeSnapshot == null ? "SUBMISSION_CREATED" : "SUBMISSION_UPDATED";
        String summary = beforeSnapshot == null ? "提交了作业" : "更新了作业提交";
        eventSubService.logAssignmentActivity(
            assignment,
            userId,
            activityType,
            summary,
            Map.of(
                "assignmentId", assignmentId,
                "submissionId", submission.getId(),
                "resubmission", beforeSnapshot != null
            ),
            beforeSnapshot == null ? 0 : 1,
            beforeSnapshot == null
                ? (submission.getCreatedAt() != null ? submission.getCreatedAt() : LocalDateTime.now())
                : LocalDateTime.now()
        );

        // 触发成就钩子：统计当前用户的提交次数
        AchievementService achievementService = achievementServiceProvider.getIfAvailable();
        if (achievementService != null && beforeSnapshot == null) {
            Long submissionCount = submissionMapper.selectCount(new LambdaQueryWrapper<Submission>()
                .eq(Submission::getUserId, userId));
            achievementService.triggerCoursesCompleted(userId, submissionCount == null ? 1 : submissionCount.intValue());
        }

        // 异步触发查重
        com.example.learning.modules.work.service.PlagiarismService plagiarismService = plagiarismServiceProvider.getIfAvailable();
        if (plagiarismService != null && submission.getId() != null && content != null && !content.isBlank()) {
            plagiarismService.checkOnSubmit(submission.getId());
        }

        return submission;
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
