package com.example.learning.modules.stats;
import lombok.Data;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.modules.cms.entity.Notice;
import com.example.learning.modules.cms.service.CmsService;
import com.example.learning.modules.stats.model.TeacherActivityItem;
import com.example.learning.modules.stats.model.TeacherActivityItem.ActivityType;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import com.example.learning.modules.work.service.AssignmentService;
import com.example.learning.modules.work.service.AssignmentService.TeacherAssignmentView;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.Submission;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 教师活动流服务：聚合公告、作业等事件，供教师端仪表盘使用。
 */
@Service
public class TeacherActivityService {

    private static final DateTimeFormatter DEADLINE_FORMATTER = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private final CmsService cmsService;
    private final AssignmentService assignmentService;
    private final SubmissionMapper submissionMapper;

    public TeacherActivityService(CmsService cmsService,
                                  AssignmentService assignmentService,
                                  SubmissionMapper submissionMapper) {
        this.cmsService = cmsService;
        this.assignmentService = assignmentService;
        this.submissionMapper = submissionMapper;
    }

    /**
     * 获取教师最近的活动动态。
     *
     * @param teacherId 教师 ID
     * @param typeFilter 活动类型过滤，可为空
     * @param limit 返回数量上限，<=0 表示不限
     */
    public List<TeacherActivityItem> latestActivities(Long teacherId, ActivityType typeFilter, int limit) {
        if (teacherId == null) {
            return List.of();
        }
        List<TeacherActivityItem> items = new ArrayList<>();
        items.addAll(buildNoticeActivities(limit));
        items.addAll(buildAssignmentActivities(teacherId));

        items.sort(Comparator.comparing(TeacherActivityItem::timestamp, Comparator.nullsLast(LocalDateTime::compareTo)).reversed());

        List<TeacherActivityItem> filtered = typeFilter == null
            ? items
            : items.stream().filter(item -> item.type() == typeFilter).toList();

        if (limit > 0 && filtered.size() > limit) {
            return new ArrayList<>(filtered.subList(0, limit));
        }
        return filtered;
    }

    private List<TeacherActivityItem> buildNoticeActivities(int limit) {
        List<Notice> notices = cmsService.listNotices();
        if (notices == null || notices.isEmpty()) {
            return List.of();
        }
        int effectiveLimit = limit > 0 ? Math.min(limit, 5) : 5;
        return notices.stream()
            .limit(effectiveLimit)
            .map(notice -> new TeacherActivityItem(
                ActivityType.NOTICE,
                "notice-" + notice.getId(),
                notice.getTitle(),
                truncate(notice.getContent(), 120),
                "公告",
                notice.getCreatedAt(),
                null,
                null,
                null,
                null
            ))
            .toList();
    }

    private List<TeacherActivityItem> buildAssignmentActivities(Long teacherId) {
        List<TeacherAssignmentView> views = assignmentService.listTeachingAssignments(teacherId);
        if (views == null || views.isEmpty()) {
            return List.of();
        }
        List<Long> assignmentIds = views.stream()
            .map(view -> view.assignment().getId())
            .filter(Objects::nonNull)
            .toList();
        Map<Long, LocalDateTime> latestUngraded = findLatestUngraded(assignmentIds);

        List<TeacherActivityItem> items = new ArrayList<>();
        Set<Long> pendingIds = new HashSet<>();

        for (TeacherAssignmentView view : views) {
            long pending = Math.max(0, view.submissionCount() - view.gradedCount());
            if (pending <= 0) {
                continue;
            }
            Long assignmentId = view.assignment().getId();
            LocalDateTime timestamp = latestUngraded.getOrDefault(assignmentId, view.assignment().getCreatedAt());
            items.add(new TeacherActivityItem(
                ActivityType.ASSIGNMENT_PENDING,
                "assignment-pending-" + assignmentId,
                view.assignment().getTitle(),
                buildPendingSummary(view, pending),
                "待批改",
                timestamp,
                buildAssignmentLink(assignmentId),
                view.course() != null ? view.course().getTitle() : null,
                view.classroom() != null ? view.classroom().getName() : null,
                pending
            ));
            pendingIds.add(assignmentId);
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime horizon = now.plusDays(2);
        for (TeacherAssignmentView view : views) {
            Assignment assignment = view.assignment();
            Long assignmentId = assignment.getId();
            LocalDateTime deadline = assignment.getDeadline();
            if (deadline == null) {
                continue;
            }
            if (pendingIds.contains(assignmentId)) {
                continue;
            }
            if (deadline.isAfter(now) && deadline.isBefore(horizon)) {
                items.add(new TeacherActivityItem(
                    ActivityType.ASSIGNMENT_DEADLINE,
                    "assignment-deadline-" + assignmentId,
                    assignment.getTitle(),
                    buildDeadlineSummary(view),
                    "即将截止",
                    deadline,
                    buildAssignmentLink(assignmentId),
                    view.course() != null ? view.course().getTitle() : null,
                    view.classroom() != null ? view.classroom().getName() : null,
                    null
                ));
            }
        }
        return items;
    }

    private Map<Long, LocalDateTime> findLatestUngraded(List<Long> assignmentIds) {
        if (assignmentIds == null || assignmentIds.isEmpty()) {
            return Map.of();
        }
        List<Submission> submissions = submissionMapper.selectList(new LambdaQueryWrapper<Submission>()
            .in(Submission::getAssignmentId, assignmentIds)
            .isNull(Submission::getGradedAt));
        if (submissions == null || submissions.isEmpty()) {
            return Map.of();
        }
        Map<Long, LocalDateTime> map = new HashMap<>();
        for (Submission submission : submissions) {
            LocalDateTime time = submission.getCreatedAt();
            map.merge(submission.getAssignmentId(), time, (existing, candidate) ->
                candidate != null && (existing == null || candidate.isAfter(existing)) ? candidate : existing);
        }
        return map;
    }

    private String buildPendingSummary(TeacherAssignmentView view, long pending) {
        StringBuilder builder = new StringBuilder();
        builder.append("未批改 ").append(pending).append(" / ").append(view.submissionCount()).append(" 份提交");
        if (view.classroom() != null && view.classroom().getName() != null) {
            builder.append(" · ").append(view.classroom().getName());
        }
        if (view.assignment().getDeadline() != null) {
            builder.append(" · 截止 ").append(DEADLINE_FORMATTER.format(view.assignment().getDeadline()));
        }
        return builder.toString();
    }

    private String buildDeadlineSummary(TeacherAssignmentView view) {
        StringBuilder builder = new StringBuilder();
        builder.append("截止时间 ").append(DEADLINE_FORMATTER.format(view.assignment().getDeadline()));
        if (view.classroom() != null && view.classroom().getName() != null) {
            builder.append(" · ").append(view.classroom().getName());
        }
        return builder.toString();
    }

    private String buildAssignmentLink(Long assignmentId) {
        return assignmentId == null ? null : "/teach/assignments?assignmentId=" + assignmentId;
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max) + "…";
    }
}

