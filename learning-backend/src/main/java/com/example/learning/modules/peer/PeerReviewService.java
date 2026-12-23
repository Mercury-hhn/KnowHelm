package com.example.learning.modules.peer;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.peer.entity.PeerReviewAssignment;
import com.example.learning.modules.peer.entity.PeerReviewResult;
import com.example.learning.modules.peer.entity.PeerReviewTask;
import com.example.learning.modules.peer.mapper.PeerReviewAssignmentMapper;
import com.example.learning.modules.peer.mapper.PeerReviewResultMapper;
import com.example.learning.modules.peer.mapper.PeerReviewTaskMapper;
import com.example.learning.modules.peer.model.PeerReviewTaskView;
import com.example.learning.modules.peer.model.PeerReviewTaskStateView;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import com.example.learning.modules.work.service.AssignmentGuardSubService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PeerReviewService {

    // FUNC-003 FIX: 使用安全随机数生成器
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final PeerReviewTaskMapper taskMapper;
    private final PeerReviewAssignmentMapper assignmentMapper;
    private final PeerReviewResultMapper resultMapper;
    private final SubmissionMapper submissionMapper;
    private final AssignmentMapper workAssignmentMapper;
    private final AssignmentGuardSubService assignmentGuardSubService;

    @Transactional(readOnly = true)
    public PeerReviewTaskStateView getTaskState(Long operatorId, boolean isAdmin, Long assignmentId) {
        assignmentGuardSubService.assertAssignmentOwnedBy(operatorId, assignmentId, isAdmin);
        PeerReviewTask task = taskMapper.selectOne(new LambdaQueryWrapper<PeerReviewTask>()
            .eq(PeerReviewTask::getAssignmentId, assignmentId));
        if (task == null) return null;
        long assignments = assignmentMapper.selectCount(new LambdaQueryWrapper<PeerReviewAssignment>()
            .eq(PeerReviewAssignment::getTaskId, task.getId()));
        return new PeerReviewTaskStateView(task.getId(), task.getAssignmentId(), task.getStatus(),
            task.getPeerCount(), task.getMaxScore(), task.getRubric(), assignments);
    }

    @Transactional
    public PeerReviewTask setup(Long operatorId, boolean isAdmin, Long assignmentId, int peerCount, String rubric, int maxScore) {
        assignmentGuardSubService.assertAssignmentOwnedBy(operatorId, assignmentId, isAdmin);
        if (peerCount <= 0 || maxScore <= 0) {
            throw new BizException(400, "互评人数和满分必须是正整数");
        }

        // P1-10 FIX: Lock assignment row first, then get submissions inside transaction
        if (taskMapper.lockAssignmentRow(assignmentId) == null) {
            throw new BizException(404, "作业不存在");
        }
        assignmentGuardSubService.assertAssignmentOwnedBy(operatorId, assignmentId, isAdmin);

        PeerReviewTask existing = taskMapper.selectOne(
            new LambdaQueryWrapper<PeerReviewTask>().eq(PeerReviewTask::getAssignmentId, assignmentId));
        if (existing != null) {
            if (!"OPEN".equals(existing.getStatus())
                    || assignmentMapper.selectCount(new LambdaQueryWrapper<PeerReviewAssignment>()
                        .eq(PeerReviewAssignment::getTaskId, existing.getId())) > 0
                    || resultMapper.selectCount(new LambdaQueryWrapper<PeerReviewResult>()
                        .eq(PeerReviewResult::getTaskId, existing.getId())) > 0) {
                throw new BizException(409, "该作业已开启互评");
            }
            if (existing.getPeerCount() == null || existing.getPeerCount() <= 0
                    || existing.getMaxScore() == null || existing.getMaxScore() <= 0) {
                throw new BizException(409, "已有互评规则无效，请联系管理员");
            }
        }

        // P1-10 FIX: Fetch submissions inside transaction after lock acquired
        List<Submission> submissions = submissionMapper.selectList(
            new LambdaQueryWrapper<Submission>().eq(Submission::getAssignmentId, assignmentId));
        List<Long> submitterIds = submissions.stream().map(Submission::getUserId)
            .filter(id -> id != null).distinct().collect(Collectors.toList());
        if (submitterIds.size() < 2) {
            throw new BizException(409, "至少需要两名学生提交后才能开启互评");
        }

        PeerReviewTask task = existing;
        if (task == null) {
            task = new PeerReviewTask();
            task.setAssignmentId(assignmentId);
            task.setPeerCount(peerCount);
            task.setRubric(rubric);
            task.setMaxScore(maxScore);
            task.setStatus("OPEN");
            task.setCreatedBy(operatorId);
            task.setCreatedAt(OffsetDateTime.now());
            taskMapper.insert(task);
        }

        // P1-10 FIX: Shuffle and assign reviewers inside transaction
        // All operations now atomic - prevents race conditions
        for (Submission sub : submissions) {
            List<Long> candidates = new ArrayList<>(submitterIds);
            candidates.removeIf(id -> id.equals(sub.getUserId()));
            // FUNC-003 FIX: 使用安全随机数生成器
            Collections.shuffle(candidates, SECURE_RANDOM);
            int count = Math.min(task.getPeerCount(), candidates.size());
            for (int i = 0; i < count; i++) {
                PeerReviewAssignment pra = new PeerReviewAssignment();
                pra.setTaskId(task.getId());
                pra.setReviewerId(candidates.get(i));
                pra.setSubmissionId(sub.getId());
                assignmentMapper.insert(pra);
            }
        }
        return task;
    }

    @Transactional
    public PeerReviewTask close(Long operatorId, boolean isAdmin, Long assignmentId) {
        assignmentGuardSubService.assertAssignmentOwnedBy(operatorId, assignmentId, isAdmin);
        // Same assignment -> task order as setup; submit never takes an assignment lock.
        if (taskMapper.lockAssignmentRow(assignmentId) == null) {
            throw new BizException(404, "作业不存在");
        }
        assignmentGuardSubService.assertAssignmentOwnedBy(operatorId, assignmentId, isAdmin);
        PeerReviewTask found = taskMapper.selectOne(
            new LambdaQueryWrapper<PeerReviewTask>().eq(PeerReviewTask::getAssignmentId, assignmentId));
        PeerReviewTask task = found == null ? null : taskMapper.lockTaskRow(found.getId());
        if (task == null) throw new BizException(404, "互评任务不存在");
        if ("CLOSED".equals(task.getStatus())) return task;
        task.setStatus("CLOSED");
        if (taskMapper.updateById(task) != 1) throw new BizException(503, "互评任务关闭失败");
        return task;
    }

    /**
     * P2-04: 将已关闭互评任务的互评均分采纳写入对应作业提交成绩（不覆盖已有教师人工评分）。
     */
    @Transactional
    public Map<String, Object> applyScoresToSubmissions(Long operatorId, boolean isAdmin, Long assignmentId) {
        assignmentGuardSubService.assertAssignmentOwnedBy(operatorId, assignmentId, isAdmin);
        PeerReviewTask task = taskMapper.selectOne(
            new LambdaQueryWrapper<PeerReviewTask>().eq(PeerReviewTask::getAssignmentId, assignmentId));
        if (task == null) {
            throw new BizException(404, "互评任务不存在");
        }
        if (!"CLOSED".equalsIgnoreCase(task.getStatus())) {
            throw new BizException(409, "请先关闭互评任务后再采纳互评成绩");
        }
        List<PeerReviewResult> results = resultMapper.selectList(
            new LambdaQueryWrapper<PeerReviewResult>().eq(PeerReviewResult::getTaskId, task.getId()));
        Map<Long, List<PeerReviewResult>> bySubmission = results.stream()
            .filter(r -> r.getSubmissionId() != null && r.getScore() != null)
            .collect(Collectors.groupingBy(PeerReviewResult::getSubmissionId));

        int applied = 0;
        int skipped = 0;
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        for (Map.Entry<Long, List<PeerReviewResult>> entry : bySubmission.entrySet()) {
            Submission submission = submissionMapper.selectById(entry.getKey());
            if (submission == null || !assignmentId.equals(submission.getAssignmentId())) {
                skipped++;
                continue;
            }
            if (submission.getScore() != null) {
                skipped++;
                continue;
            }
            double avg = entry.getValue().stream().mapToInt(PeerReviewResult::getScore).average().orElse(0d);
            submission.setScore((int) Math.round(avg));
            submission.setGradedAt(now);
            submissionMapper.updateById(submission);
            applied++;
        }
        return Map.of("assignmentId", assignmentId, "appliedCount", applied, "skippedCount", skipped);
    }

    public List<PeerReviewTaskView> myTasks(Long reviewerId, Long assignmentId) {
        PeerReviewTask task = taskMapper.selectOne(
            new LambdaQueryWrapper<PeerReviewTask>().eq(PeerReviewTask::getAssignmentId, assignmentId));
        if (task == null) return List.of();

        Assignment assignment = workAssignmentMapper.selectById(assignmentId);
        List<PeerReviewAssignment> assignments = assignmentMapper.selectList(
            new LambdaQueryWrapper<PeerReviewAssignment>()
                .eq(PeerReviewAssignment::getTaskId, task.getId())
                .eq(PeerReviewAssignment::getReviewerId, reviewerId));

        return assignments.stream()
            .map(a -> toView(reviewerId, task, assignment, a))
            .collect(Collectors.toList());
    }

    public List<PeerReviewTaskView> myAllTasks(Long reviewerId) {
        List<PeerReviewAssignment> assignments = assignmentMapper.selectList(
            new LambdaQueryWrapper<PeerReviewAssignment>().eq(PeerReviewAssignment::getReviewerId, reviewerId));
        if (assignments.isEmpty()) return List.of();

        return assignments.stream()
            .map(a -> {
                PeerReviewTask task = taskMapper.selectById(a.getTaskId());
                if (task == null) return null;
                Assignment assignment = workAssignmentMapper.selectById(task.getAssignmentId());
                return toView(reviewerId, task, assignment, a);
            })
            .filter(item -> item != null)
            .collect(Collectors.toList());
    }

    @Transactional
    public PeerReviewResult submitReview(Long reviewerId, Long taskId, Long submissionId, int score, String comment) {
        validateComment(comment);
        // Re-read OPEN under the same database lock used by close before any result insert.
        PeerReviewTask task = taskMapper.lockTaskRow(taskId);
        if (task == null) throw new BizException(404, "互评任务不存在");
        if (!"OPEN".equals(task.getStatus())) {
            throw new BizException(409, "互评任务未开放");
        }
        int maxScore = task.getMaxScore() == null ? 100 : task.getMaxScore();
        if (score < 0 || score > maxScore) {
            throw new BizException(400, "评分范围应为0-" + maxScore);
        }

        PeerReviewAssignment assignment = assignmentMapper.selectOne(
            new LambdaQueryWrapper<PeerReviewAssignment>()
                .eq(PeerReviewAssignment::getTaskId, taskId)
                .eq(PeerReviewAssignment::getReviewerId, reviewerId)
                .eq(PeerReviewAssignment::getSubmissionId, submissionId));
        if (assignment == null) {
            throw new BizException(403, "无权提交该互评任务");
        }

        Submission submission = submissionMapper.selectById(submissionId);
        if (submission == null || !task.getAssignmentId().equals(submission.getAssignmentId())) {
            throw new BizException(404, "互评提交不存在");
        }

        PeerReviewResult result = new PeerReviewResult();
        result.setTaskId(taskId);
        result.setReviewerId(reviewerId);
        result.setSubmissionId(submissionId);
        result.setScore(score);
        result.setComment(comment);
        result.setSubmittedAt(OffsetDateTime.now());

        int submitted = resultMapper.insertSubmittedIfAbsent(result);
        if (submitted == 0) {
            throw new BizException(409, "互评提交后无法修改");
        }
        PeerReviewResult saved = resultMapper.selectOne(
            new LambdaQueryWrapper<PeerReviewResult>()
                .eq(PeerReviewResult::getTaskId, taskId)
                .eq(PeerReviewResult::getReviewerId, reviewerId)
                .eq(PeerReviewResult::getSubmissionId, submissionId));
        if (saved == null || saved.getId() == null) {
            throw new BizException(500, "互评提交保存异常，请稍后重试");
        }
        return saved;
    }

    private void validateComment(String comment) {
        // P1-12 FIX: Validate comment is not empty
        if (comment == null || comment.trim().isEmpty()) {
            throw new BizException(400, "互评评语不能为空");
        }
        if (comment.length() > 1000) {
            throw new BizException(400, "互评评语不能超过1000字符");
        }
        // P1-12 FIX: Ensure meaningful content (at least 10 characters)
        if (comment.trim().length() < 10) {
            throw new BizException(400, "互评评语至少需要10个字符");
        }
    }

    private PeerReviewTaskView toView(
            Long reviewerId,
            PeerReviewTask task,
            Assignment assignment,
            PeerReviewAssignment reviewAssignment) {
        Submission sub = submissionMapper.selectById(reviewAssignment.getSubmissionId());
        PeerReviewResult result = resultMapper.selectOne(
            new LambdaQueryWrapper<PeerReviewResult>()
                .eq(PeerReviewResult::getTaskId, task.getId())
                .eq(PeerReviewResult::getReviewerId, reviewerId)
                .eq(PeerReviewResult::getSubmissionId, reviewAssignment.getSubmissionId()));

        PeerReviewTaskView item = new PeerReviewTaskView();
        item.setTaskId(task.getId());
        item.setSubmissionId(reviewAssignment.getSubmissionId());
        item.setAssignmentId(task.getAssignmentId());
        item.setAssignmentTitle(assignment != null ? assignment.getTitle() : null);
        item.setDeadline(assignment != null ? assignment.getDeadline() : null);
        item.setContent(sub != null ? sub.getContent() : null);
        item.setSubmittedAt(sub != null ? sub.getCreatedAt() : null);
        item.setRubric(task.getRubric());
        item.setMaxScore(task.getMaxScore());
        item.setSubmitted(result != null && result.getSubmittedAt() != null);
        item.setScore(result != null ? result.getScore() : null);
        item.setComment(result != null ? result.getComment() : null);
        item.setStatus(item.getSubmitted() ? "COMPLETED" : "PENDING");
        item.setTaskStatus(task.getStatus());
        return item;
    }

    public List<Map<String, Object>> getReport(Long operatorId, boolean isAdmin, Long assignmentId) {
        assignmentGuardSubService.assertAssignmentOwnedBy(operatorId, assignmentId, isAdmin);

        PeerReviewTask task = taskMapper.selectOne(
            new LambdaQueryWrapper<PeerReviewTask>().eq(PeerReviewTask::getAssignmentId, assignmentId));
        if (task == null) return List.of();

        // P1-14 FIX: Filter only submitted results to ensure consistent score calculation
        // Only count reviews with submittedAt != null to avoid race conditions
        List<PeerReviewResult> results = resultMapper.selectList(
            new LambdaQueryWrapper<PeerReviewResult>().eq(PeerReviewResult::getTaskId, task.getId()));

        Set<Long> validSubmissions = submissionMapper.selectList(
            new LambdaQueryWrapper<Submission>().eq(Submission::getAssignmentId, assignmentId))
            .stream().map(Submission::getId).collect(Collectors.toSet());
        Map<Long, Set<Long>> assignedReviewers = assignmentMapper.selectList(
            new LambdaQueryWrapper<PeerReviewAssignment>().eq(PeerReviewAssignment::getTaskId, task.getId()))
            .stream().collect(Collectors.groupingBy(PeerReviewAssignment::getSubmissionId,
                Collectors.mapping(PeerReviewAssignment::getReviewerId, Collectors.toSet())));

        int maxScore = task.getMaxScore() == null ? 100 : task.getMaxScore();
        Map<Long, List<PeerReviewResult>> bySubmission = results.stream()
            .filter(r -> r.getSubmittedAt() != null && isValidScore(r.getScore(), maxScore))
            .filter(r -> validSubmissions.contains(r.getSubmissionId())
                && assignedReviewers.getOrDefault(r.getSubmissionId(), Set.of()).contains(r.getReviewerId()))
            .collect(Collectors.groupingBy(PeerReviewResult::getSubmissionId));

        return bySubmission.entrySet().stream().map(entry -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("submissionId", entry.getKey());
            double avg = entry.getValue().stream()
                .mapToInt(PeerReviewResult::getScore)
                .average().orElse(0);
            row.put("avgScore", Math.round(avg));
            row.put("reviewCount", entry.getValue().size());
            row.put("comments", entry.getValue().stream().map(PeerReviewResult::getComment).collect(Collectors.toList()));
            return row;
        }).collect(Collectors.toList());
    }

    private boolean isValidScore(Integer score, int maxScore) {
        return score != null && score >= 0 && score <= maxScore;
    }
}
