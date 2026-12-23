package com.example.learning.modules.profile.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.CollectionUtils;
import com.example.learning.modules.classroom.entity.ClassActivityLog;
import com.example.learning.modules.classroom.entity.ClassMember;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassActivityLogMapper;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.entity.Progress;
import com.example.learning.modules.learn.entity.StudySession;
import com.example.learning.modules.learn.entity.StudySessionStatus;
import com.example.learning.modules.learn.mapper.ProgressMapper;
import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.example.learning.modules.learn.service.StudySessionService;
import com.example.learning.modules.profile.entity.TeacherProfile;
import com.example.learning.modules.profile.entity.UserProfile;
import com.example.learning.modules.profile.mapper.TeacherProfileMapper;
import com.example.learning.modules.profile.mapper.UserProfileMapper;
import com.example.learning.modules.profile.model.TeacherAlertSettings;
import com.example.learning.modules.stats.model.DailyDuration;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.AssignmentAudit;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.AssignmentAuditMapper;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IntSummaryStatistics;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.util.StringUtils;

/**
 * 画像服务：提供用户/教师画像快照查询、刷新和告警配置写入。
 */
@Service
public class ProfileService {

    private final UserProfileMapper userProfileMapper;
    private final TeacherProfileMapper teacherProfileMapper;
    private final ClassActivityLogMapper classActivityLogMapper;
    private final StudySessionService studySessionService;
    private final StudySessionMapper studySessionMapper;
    private final ProgressMapper progressMapper;
    private final SubmissionMapper submissionMapper;
    private final CourseMapper courseMapper;
    private final ClassroomMapper classroomMapper;
    private final ClassMemberMapper classMemberMapper;
    private final AssignmentMapper assignmentMapper;
    private final AssignmentAuditMapper assignmentAuditMapper;
    private final ObjectMapper objectMapper;

    public ProfileService(UserProfileMapper userProfileMapper,
                          TeacherProfileMapper teacherProfileMapper,
                          ClassActivityLogMapper classActivityLogMapper,
                          StudySessionService studySessionService,
                          StudySessionMapper studySessionMapper,
                          ProgressMapper progressMapper,
                          SubmissionMapper submissionMapper,
                          CourseMapper courseMapper,
                          ClassroomMapper classroomMapper,
                          ClassMemberMapper classMemberMapper,
                          AssignmentMapper assignmentMapper,
                          AssignmentAuditMapper assignmentAuditMapper,
                          ObjectMapper objectMapper) {
        this.userProfileMapper = userProfileMapper;
        this.teacherProfileMapper = teacherProfileMapper;
        this.classActivityLogMapper = classActivityLogMapper;
        this.studySessionService = studySessionService;
        this.studySessionMapper = studySessionMapper;
        this.progressMapper = progressMapper;
        this.submissionMapper = submissionMapper;
        this.courseMapper = courseMapper;
        this.classroomMapper = classroomMapper;
        this.classMemberMapper = classMemberMapper;
        this.assignmentMapper = assignmentMapper;
        this.assignmentAuditMapper = assignmentAuditMapper;
        this.objectMapper = objectMapper;
    }

    public UserProfile getOrCreateUserProfile(Long userId) {
        return Optional.ofNullable(userProfileMapper.selectOne(new LambdaQueryWrapper<UserProfile>()
                .eq(UserProfile::getUserId, userId)))
            .orElseGet(() -> initializeUserProfile(userId));
    }

    public TeacherProfile getOrCreateTeacherProfile(Long userId) {
        return Optional.ofNullable(findTeacherProfile(userId))
            .orElseGet(() -> initializeTeacherProfile(userId));
    }

    /** Read-only lookup: administrative inspection must not create another user's profile. */
    public TeacherProfile findTeacherProfile(Long userId) {
        return teacherProfileMapper.selectOne(new LambdaQueryWrapper<TeacherProfile>()
            .eq(TeacherProfile::getUserId, userId));
    }

    private UserProfile initializeUserProfile(Long userId) {
        UserProfile profile = new UserProfile();
        profile.setUserId(userId);
        profile.setTotalStudySeconds(0L);
        profile.setCompletedCourses(0);
        profile.setWeeklyStudySeconds(0L);
        profile.setMonthlyStudySeconds(0L);
        profile.setActiveDays7d(0);
        profile.setActiveDays30d(0);
        profile.setCompletionRate(0d);
        profile.setConsistencyScore(0d);
        profile.setStreakDays(0);
        profile.setAiSessionCount(0);
        profile.setCreatedAt(LocalDateTime.now());
        profile.setUpdatedAt(LocalDateTime.now());
        userProfileMapper.insert(profile);
        return profile;
    }

    private TeacherProfile initializeTeacherProfile(Long userId) {
        TeacherProfile profile = new TeacherProfile();
        profile.setUserId(userId);
        profile.setTotalClasses(0);
        profile.setTotalLearners(0);
        profile.setAvgGradingDelayHours(0d);
        profile.setActiveClassrooms30d(0);
        profile.setAiReviewSessions(0);
        profile.setResponseMedianMinutes(0d);
        profile.setSatisfactionScore(0d);
        profile.setCreatedAt(LocalDateTime.now());
        profile.setUpdatedAt(LocalDateTime.now());
        teacherProfileMapper.insert(profile);
        return profile;
    }

    /**
     * 刷新学生画像快照：聚合学习时长、活跃度、作业完成度等指标。
     */
    @Transactional
    public void refreshUserProfileSnapshot(Long userId) {
        if (userId == null) {
            return;
        }
        UserProfile profile = getOrCreateUserProfile(userId);
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();
        LocalDate start30 = today.minusDays(29);
        LocalDate start7 = today.minusDays(6);

        List<DailyDuration> dailyDurations = studySessionMapper.sumDailyDurationForUser(userId, start30.atStartOfDay());
        HashMap<LocalDate, Long> durationMap = new HashMap<>();
        for (DailyDuration item : dailyDurations) {
            if (item.getStatDate() != null) {
                durationMap.merge(item.getStatDate(), safeLong(item.getTotalSeconds()), Long::sum);
            }
        }

        long totalSeconds = Math.max(0L, studySessionService.totalDurationSeconds(userId));
        long monthlySeconds = durationMap.values().stream().mapToLong(Long::longValue).sum();
        long weeklySeconds = durationMap.entrySet().stream()
            .filter(entry -> !entry.getKey().isBefore(start7))
            .mapToLong(entry -> entry.getValue() == null ? 0L : entry.getValue())
            .sum();

        List<Progress> recentProgress = progressMapper.selectList(new LambdaQueryWrapper<Progress>()
            .eq(Progress::getUserId, userId)
            .ge(Progress::getLastLearnAt, start30.atStartOfDay()));
        Set<LocalDate> progressDays = recentProgress.stream()
            .filter(item -> item.getLastLearnAt() != null)
            .map(item -> item.getLastLearnAt().toLocalDate())
            .collect(Collectors.toCollection(HashSet::new));

        int activeDays30 = (int) durationMap.entrySet().stream()
            .filter(entry -> entry.getValue() != null && entry.getValue() > 0)
            .count();
        int activeDays7 = (int) durationMap.entrySet().stream()
            .filter(entry -> !entry.getKey().isBefore(start7) && entry.getValue() != null && entry.getValue() > 0)
            .count();

        for (LocalDate day : progressDays) {
            if (!day.isBefore(start7) && durationMap.getOrDefault(day, 0L) <= 0L) {
                activeDays7 += 1;
            }
            if (durationMap.getOrDefault(day, 0L) <= 0L) {
                activeDays30 += 1;
            }
        }

        List<Progress> progressList = progressMapper.selectList(new LambdaQueryWrapper<Progress>()
            .eq(Progress::getUserId, userId));
        int completedCourses = (int) progressList.stream()
            .filter(item -> item.getProgress() != null && item.getProgress() >= 100)
            .count();
        IntSummaryStatistics completionStats = progressList.stream()
            .filter(item -> item.getProgress() != null)
            .mapToInt(Progress::getProgress)
            .summaryStatistics();
        double completionRate = completionStats.getCount() == 0 ? 0d : round(completionStats.getAverage(), 1);

        int streakDays = calculateLearningStreak(today, durationMap, progressDays);

        LambdaQueryWrapper<StudySession> assistantWrapper = new LambdaQueryWrapper<StudySession>()
            .eq(StudySession::getUserId, userId)
            .eq(StudySession::getSource, "assistant")
            .ne(StudySession::getStatus, StudySessionStatus.CANCELLED);
        Long aiSessionCount = studySessionMapper.selectCount(assistantWrapper);
        Long totalSessions = studySessionMapper.selectCount(new LambdaQueryWrapper<StudySession>()
            .eq(StudySession::getUserId, userId)
            .ne(StudySession::getStatus, StudySessionStatus.CANCELLED));

        LocalDateTime lastSessionAt = studySessionMapper.selectList(new LambdaQueryWrapper<StudySession>()
                .eq(StudySession::getUserId, userId)
                .ne(StudySession::getStatus, StudySessionStatus.CANCELLED)
                .orderByDesc(StudySession::getEndAt, StudySession::getStartAt)
                .last("LIMIT 1"))
            .stream()
            .map(session -> session.getEndAt() != null ? session.getEndAt() : session.getStartAt())
            .filter(item -> item != null)
            .findFirst()
            .orElse(null);

        LocalDateTime lastProgressAt = progressList.stream()
            .filter(item -> item.getLastLearnAt() != null)
            .map(Progress::getLastLearnAt)
            .max(Comparator.naturalOrder())
            .orElse(null);

        LocalDateTime lastActiveAt = StreamUtils.max(lastSessionAt, lastProgressAt, profile.getLastActiveAt());

        profile.setTotalStudySeconds(totalSeconds);
        profile.setWeeklyStudySeconds(Math.max(weeklySeconds, 0L));
        profile.setMonthlyStudySeconds(Math.max(monthlySeconds, 0L));
        profile.setActiveDays7d(Math.min(activeDays7, 7));
        profile.setActiveDays30d(Math.min(activeDays30, 30));
        profile.setCompletedCourses(completedCourses);
        profile.setCompletionRate(completionRate);
        profile.setConsistencyScore(round((profile.getActiveDays7d() / 7.0) * 100, 1));
        profile.setStreakDays(streakDays);
        if (lastActiveAt != null) {
            profile.setLastActiveAt(lastActiveAt);
        }
        profile.setAiSessionCount(aiSessionCount == null ? 0 : aiSessionCount.intValue());
        double sessionRatio = (totalSessions == null || totalSessions == 0)
            ? 0d
            : ((aiSessionCount == null ? 0d : aiSessionCount.doubleValue()) / totalSessions) * 100d;
        profile.setAiSessionRatio(round(sessionRatio, 1));
        profile.setTopCourseTags(buildTopCourseTags(recentProgress));
        profile.setUpdatedAt(now);
        userProfileMapper.updateById(profile);
    }

    /**
     * 刷新教师画像快照，聚合班级、作业批改与课堂活动指标。
     */
    @Transactional
    public void refreshTeacherProfileSnapshot(Long userId) {
        if (userId == null) {
            return;
        }
        TeacherProfile profile = getOrCreateTeacherProfile(userId);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime window30d = now.minusDays(30);

        List<Classroom> classrooms = classroomMapper.selectList(new LambdaQueryWrapper<Classroom>()
            .eq(Classroom::getTeacherId, userId));
        List<Long> classIds = classrooms.stream()
            .map(Classroom::getId)
            .filter(id -> id != null)
            .toList();
        profile.setTotalClasses(classrooms.size());

        long learnerCount = CollectionUtils.isEmpty(classIds) ? 0L
            : classMemberMapper.selectCount(new LambdaQueryWrapper<ClassMember>()
                .in(ClassMember::getClassId, classIds)
                .eq(ClassMember::getRole, "STUDENT"));
        int cappedLearners = learnerCount > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) learnerCount;
        profile.setTotalLearners(cappedLearners);

        List<Course> courses = courseMapper.selectList(new LambdaQueryWrapper<Course>()
            .eq(Course::getTeacherId, userId));
        List<Long> courseIds = courses.stream()
            .map(Course::getId)
            .filter(id -> id != null)
            .toList();

        List<Assignment> assignments = CollectionUtils.isEmpty(courseIds) ? List.of()
            : assignmentMapper.selectList(new LambdaQueryWrapper<Assignment>()
                .in(Assignment::getCourseId, courseIds));
        List<Long> assignmentIds = assignments.stream()
            .map(Assignment::getId)
            .filter(id -> id != null)
            .toList();

        List<Submission> gradedSubmissions = CollectionUtils.isEmpty(assignmentIds) ? List.of()
            : submissionMapper.selectList(new LambdaQueryWrapper<Submission>()
                .in(Submission::getAssignmentId, assignmentIds)
                .isNotNull(Submission::getCreatedAt)
                .isNotNull(Submission::getGradedAt));

        List<Long> delayMinutes = gradedSubmissions.stream()
            .map(submission -> {
                LocalDateTime created = submission.getCreatedAt();
                LocalDateTime graded = submission.getGradedAt();
                if (created == null || graded == null) {
                    return 0L;
                }
                long minutes = Duration.between(created, graded).toMinutes();
                return Math.max(0L, minutes);
            })
            .filter(minutes -> minutes >= 0)
            .toList();

        double averageDelayHours = delayMinutes.isEmpty() ? 0d
            : round(delayMinutes.stream().mapToDouble(minutes -> minutes / 60d).average().orElse(0d), 2);

        double medianDelayMinutes = 0d;
        if (!delayMinutes.isEmpty()) {
            List<Long> sorted = new ArrayList<>(delayMinutes);
            sorted.sort(Long::compareTo);
            int size = sorted.size();
            if (size % 2 == 1) {
                medianDelayMinutes = sorted.get(size / 2);
            } else {
                medianDelayMinutes = (sorted.get(size / 2 - 1) + sorted.get(size / 2)) / 2.0;
            }
            medianDelayMinutes = round(medianDelayMinutes, 2);
        }

        List<ClassActivityLog> recentLogs = CollectionUtils.isEmpty(classIds) ? List.of()
            : classActivityLogMapper.selectList(new LambdaQueryWrapper<ClassActivityLog>()
                .in(ClassActivityLog::getClassId, classIds)
                .ge(ClassActivityLog::getOccurredAt, window30d));
        Set<Long> activeClassIds = recentLogs.stream()
            .map(ClassActivityLog::getClassId)
            .filter(id -> id != null)
            .collect(Collectors.toSet());
        int activeClassrooms30d = activeClassIds.size();

        int aiReviewSessions = 0;
        LocalDateTime lastAuditAt = null;
        if (!CollectionUtils.isEmpty(assignmentIds)) {
            LambdaQueryWrapper<AssignmentAudit> auditWrapper = new LambdaQueryWrapper<AssignmentAudit>()
                .in(AssignmentAudit::getAssignmentId, assignmentIds)
                .and(wrapper -> wrapper.eq(AssignmentAudit::getAiUsed, true)
                    .or()
                    .eq(AssignmentAudit::getSource, "AI"));
            Long aiCount = assignmentAuditMapper.selectCount(auditWrapper);
            aiReviewSessions = aiCount == null ? 0 : aiCount.intValue();

            lastAuditAt = assignmentAuditMapper.selectList(new LambdaQueryWrapper<AssignmentAudit>()
                    .in(AssignmentAudit::getAssignmentId, assignmentIds)
                    .orderByDesc(AssignmentAudit::getCreatedAt)
                    .last("LIMIT 1"))
                .stream()
                .map(AssignmentAudit::getCreatedAt)
                .filter(item -> item != null)
                .findFirst()
                .orElse(null);
        }

        LocalDateTime lastSubmissionAt = gradedSubmissions.stream()
            .map(Submission::getGradedAt)
            .filter(item -> item != null)
            .max(Comparator.naturalOrder())
            .orElse(null);
        LocalDateTime lastActivityLogAt = recentLogs.stream()
            .map(ClassActivityLog::getOccurredAt)
            .filter(item -> item != null)
            .max(Comparator.naturalOrder())
            .orElse(null);

        profile.setAvgGradingDelayHours(averageDelayHours);
        profile.setResponseMedianMinutes(medianDelayMinutes);
        profile.setActiveClassrooms30d(activeClassrooms30d);
        profile.setAiReviewSessions(aiReviewSessions);
        double aiGradingRatio = gradedSubmissions.isEmpty()
            ? 0d
            : (aiReviewSessions * 100d) / gradedSubmissions.size();
        profile.setAiGradingRatio(round(aiGradingRatio, 1));
        profile.setActiveClassRank(buildActiveClassRank(classIds, recentLogs));

        LocalDateTime lastActiveAt = StreamUtils.max(lastSubmissionAt, lastAuditAt, lastActivityLogAt, profile.getLastActiveAt());
        if (lastActiveAt != null) {
            profile.setLastActiveAt(lastActiveAt);
        }
        profile.setUpdatedAt(now);
        teacherProfileMapper.updateById(profile);
    }

    public TeacherAlertSettings getTeacherAlertSettings(Long userId) {
        TeacherProfile profile = getOrCreateTeacherProfile(userId);
        String raw = profile.getAlerts();
        if (raw == null || raw.isBlank()) {
            return new TeacherAlertSettings();
        }
        try {
            return objectMapper.readValue(raw, TeacherAlertSettings.class);
        } catch (JsonProcessingException e) {
            return new TeacherAlertSettings();
        }
    }

    public TeacherAlertSettings updateTeacherAlertSettings(Long userId, TeacherAlertSettings settings) {
        TeacherProfile profile = getOrCreateTeacherProfile(userId);
        profile.setAlerts(writeAlerts(settings));
        profile.setUpdatedAt(LocalDateTime.now());
        teacherProfileMapper.updateById(profile);

        ClassActivityLog log = new ClassActivityLog();
        log.setUserId(userId);
        log.setActivityType("ALERT_CONFIG");
        log.setTitle("阈值配置更新");
        log.setSummary(String.format("完成率阈值 %.1f%% · 风险占比阈值 %.1f%%",
            settings.getCompletionThreshold(), settings.getRiskThreshold()));
        log.setImportance(0);
        log.setOccurredAt(LocalDateTime.now());
        classActivityLogMapper.insert(log);
        return settings;
    }

    private String writeAlerts(TeacherAlertSettings settings) {
        try {
            return objectMapper.writeValueAsString(settings);
        } catch (JsonProcessingException e) {
            return "{\"completionThreshold\":80,\"riskThreshold\":30}";
        }
    }

    private static long safeLong(Long value) {
        return value == null ? 0L : Math.max(value, 0L);
    }

    private static double round(double value, int scale) {
        double factor = Math.pow(10, scale);
        return Math.round(value * factor) / factor;
    }

    private String buildTopCourseTags(List<Progress> recentProgress) {
        if (recentProgress == null || recentProgress.isEmpty() || courseMapper == null) {
            return null;
        }
        Set<Long> courseIds = recentProgress.stream()
            .map(Progress::getCourseId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        if (courseIds.isEmpty()) {
            return null;
        }
        List<Course> courses = courseMapper.selectBatchIds(courseIds);
        if (courses == null || courses.isEmpty()) {
            return null;
        }
        Map<String, Integer> tagCounter = new HashMap<>();
        for (Course course : courses) {
            if (course == null || !StringUtils.hasText(course.getTags())) {
                continue;
            }
            String[] splits = course.getTags().split(",");
            for (String raw : splits) {
                String normalized = raw == null ? "" : raw.trim();
                if (!normalized.isEmpty()) {
                    tagCounter.merge(normalized, 1, Integer::sum);
                }
            }
        }
        if (tagCounter.isEmpty()) {
            return null;
        }
        List<String> topTags = tagCounter.entrySet().stream()
            .sorted((a, b) -> {
                int cmp = b.getValue().compareTo(a.getValue());
                if (cmp != 0) {
                    return cmp;
                }
                return a.getKey().compareToIgnoreCase(b.getKey());
            })
            .limit(5)
            .map(Map.Entry::getKey)
            .toList();
        return safeWriteJson(topTags);
    }

    private String buildActiveClassRank(List<Long> classIds, List<ClassActivityLog> recentLogs) {
        if (CollectionUtils.isEmpty(classIds)) {
            return null;
        }
        Map<Long, Long> counter = new HashMap<>();
        classIds.stream().filter(Objects::nonNull).forEach(id -> counter.put(id, 0L));
        if (recentLogs != null) {
            for (ClassActivityLog log : recentLogs) {
                if (log == null || log.getClassId() == null) {
                    continue;
                }
                counter.merge(log.getClassId(), 1L, Long::sum);
            }
        }
        if (counter.isEmpty()) {
            return null;
        }
        List<Long> top = counter.entrySet().stream()
            .sorted((a, b) -> {
                int cmp = b.getValue().compareTo(a.getValue());
                if (cmp != 0) {
                    return cmp;
                }
                return a.getKey().compareTo(b.getKey());
            })
            .limit(3)
            .map(Map.Entry::getKey)
            .toList();
        List<Long> cold = counter.entrySet().stream()
            .sorted((a, b) -> {
                int cmp = a.getValue().compareTo(b.getValue());
                if (cmp != 0) {
                    return cmp;
                }
                return a.getKey().compareTo(b.getKey());
            })
            .limit(3)
            .map(Map.Entry::getKey)
            .toList();
        Map<String, Object> rank = new HashMap<>();
        rank.put("top", top);
        rank.put("cold", cold);
        return safeWriteJson(rank);
    }

    private String safeWriteJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private static int calculateLearningStreak(LocalDate today,
                                               HashMap<LocalDate, Long> durationMap,
                                               Set<LocalDate> progressDays) {
        int streak = 0;
        LocalDate cursor = today;
        while (!cursor.isBefore(today.minusDays(30))) {
            boolean hasSession = durationMap.getOrDefault(cursor, 0L) > 0;
            boolean hasProgress = progressDays.contains(cursor);
            if (hasSession || hasProgress) {
                streak++;
                cursor = cursor.minusDays(1);
            } else {
                break;
            }
        }
        return streak;
    }

    private static class StreamUtils {
        private static LocalDateTime max(LocalDateTime... values) {
            return Stream.of(values)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(null);
        }
    }
}
