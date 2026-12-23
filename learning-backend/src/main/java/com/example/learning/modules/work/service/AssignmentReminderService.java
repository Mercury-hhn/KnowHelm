package com.example.learning.modules.work.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.notification.NotificationMessage;
import com.example.learning.modules.notification.NotificationService;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 作业截止提醒：每天 8:00 推送 24 小时内到期且尚未提交的作业通知。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AssignmentReminderService {

    private final AssignmentMapper assignmentMapper;
    private final SubmissionMapper submissionMapper;
    private final ClassMemberMapper classMemberMapper;
    private final NotificationService notificationService;

    @Scheduled(cron = "0 0 8 * * *")
    public void sendDailyDeadlineReminders() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime tomorrow = now.plusDays(1);

        List<Assignment> upcoming = assignmentMapper.selectList(
            new LambdaQueryWrapper<Assignment>()
                .between(Assignment::getDeadline, now, tomorrow)
                .isNotNull(Assignment::getClassId)
        );

        if (upcoming.isEmpty()) {
            return;
        }

        log.info("[REMINDER] Found {} assignments due within 24h", upcoming.size());

        for (Assignment assignment : upcoming) {
            try {
                remindForAssignment(assignment, now);
            } catch (Exception e) {
                log.warn("[REMINDER] Failed for assignment={}: {}", assignment.getId(), e.getMessage());
            }
        }
    }

    private void remindForAssignment(Assignment assignment, LocalDateTime now) {
        List<Long> classMembers = classMemberMapper.listUserIdsByClassId(assignment.getClassId());
        if (classMembers.isEmpty()) return;

        Set<Long> submitted = submissionMapper.selectList(
            new LambdaQueryWrapper<Submission>()
                .eq(Submission::getAssignmentId, assignment.getId())
        ).stream().map(Submission::getUserId).collect(Collectors.toSet());

        long hoursLeft = java.time.Duration.between(now, assignment.getDeadline()).toHours();
        String remaining = hoursLeft <= 1 ? "不足 1 小时" : hoursLeft + " 小时";

        for (Long userId : classMembers) {
            if (submitted.contains(userId)) continue;
            NotificationMessage msg = NotificationMessage.deadline(
                assignment.getId(), assignment.getTitle(), remaining);
            notificationService.pushToUser(userId, msg);
        }

        log.info("[REMINDER] assignment={} class={} total={} submitted={} reminded={}",
            assignment.getId(), assignment.getClassId(),
            classMembers.size(), submitted.size(),
            classMembers.size() - submitted.size());
    }
}
