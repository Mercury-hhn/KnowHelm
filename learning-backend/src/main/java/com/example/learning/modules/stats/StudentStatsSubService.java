package com.example.learning.modules.stats;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.entity.Progress;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.ProgressMapper;
import com.example.learning.modules.learn.service.StudySessionService;
import com.example.learning.modules.profile.entity.UserProfile;
import com.example.learning.modules.profile.mapper.UserProfileMapper;
import com.example.learning.modules.stats.model.DailyAverage;
import com.example.learning.modules.stats.model.DailyCount;
import com.example.learning.modules.stats.model.DailyDuration;
import com.example.learning.modules.stats.model.MyStatsView;
import com.example.learning.modules.stats.model.StudentDashboardStats;
import com.example.learning.modules.stats.model.WeeklyTrendsView;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import com.example.learning.modules.work.service.AssignmentService;
import com.example.learning.modules.work.service.AssignmentService.StudentAssignmentView;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 学生统计子服务：负责学生端个人学习概要、仪表盘指标与近 7 天趋势数据的计算。
 */
@Slf4j
@Service
public class StudentStatsSubService {

    private final EnrollMapper enrollMapper;
    private final ProgressMapper progressMapper;
    private final SubmissionMapper submissionMapper;
    private final AssignmentService assignmentService;
    private final StudySessionService studySessionService;
    private final UserProfileMapper userProfileMapper;
    private final ObjectMapper objectMapper;

    public StudentStatsSubService(EnrollMapper enrollMapper,
                                  ProgressMapper progressMapper,
                                  SubmissionMapper submissionMapper,
                                  AssignmentService assignmentService,
                                  StudySessionService studySessionService,
                                  UserProfileMapper userProfileMapper,
                                  ObjectMapper objectMapper) {
        this.enrollMapper = enrollMapper;
        this.progressMapper = progressMapper;
        this.submissionMapper = submissionMapper;
        this.assignmentService = assignmentService;
        this.studySessionService = studySessionService;
        this.userProfileMapper = userProfileMapper;
        this.objectMapper = objectMapper;
    }

    /**
     * 查询指定用户的学习概要。
     *
     * @param userId 当前登录用户 ID
     * @return 学习概要视图
     */
    public MyStatsView myStats(Long userId) {
        List<Enroll> enrolls = enrollMapper.selectList(new LambdaQueryWrapper<Enroll>().eq(Enroll::getUserId, userId));
        List<Progress> progresses = progressMapper.selectList(new LambdaQueryWrapper<Progress>().eq(Progress::getUserId, userId));
        long finished = progresses.stream().filter(p -> p.getProgress() != null && p.getProgress() == 100).count();

        Double personalAverage = recordedProgressAverage(progresses);

        Set<Long> courseIds = enrolls.stream()
            .map(Enroll::getCourseId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Double cohortAverage = null;
        if (!courseIds.isEmpty()) {
            List<Progress> cohortProgress = progressMapper.selectList(
                new LambdaQueryWrapper<Progress>().in(Progress::getCourseId, courseIds)
            );
            cohortAverage = recordedProgressAverage(cohortProgress);
        }

        long totalSeconds = studySessionService.totalDurationSeconds(userId);
        // Progress declarations are not evidence of elapsed study time.
        double totalHours = Math.round((totalSeconds / 3600d) * 10d) / 10d;
        return new MyStatsView(
            enrolls.size(),
            finished,
            totalHours,
            personalAverage,
            cohortAverage
        );
    }

    // This legacy summary averages recorded sections, not all enrolled sections.
    // No observations means unavailable; an actual recorded zero remains zero.
    private Double recordedProgressAverage(List<Progress> records) {
        var average = records.stream().map(Progress::getProgress)
            .filter(Objects::nonNull).mapToInt(Integer::intValue).average();
        return average.isPresent() ? roundPercentage(average.getAsDouble()) : null;
    }

    /**
     * 构建学生端仪表盘所需指标。
     *
     * @param userId 当前登录用户 ID
     * @return 学生仪表盘统计数据
     */
    public StudentDashboardStats studentDashboard(Long userId) {
        List<StudentAssignmentView> assignments = assignmentService.listLearningAssignments(userId);
        long totalAssignments = assignments.size();
        long submittedAssignments = assignments.stream()
            .filter(view -> view.submission() != null)
            .count();
        long gradedAssignments = assignments.stream()
            .filter(view -> view.submission() != null && view.submission().getScore() != null)
            .count();
        long pendingAssignments = totalAssignments - submittedAssignments;
        double submissionRate = totalAssignments == 0
            ? 0
            : roundPercentage(((double) submittedAssignments / totalAssignments) * 100);
        double gradedRate = submittedAssignments == 0
            ? 0
            : roundPercentage(((double) gradedAssignments / submittedAssignments) * 100);

        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(6);
        LocalDateTime startDateTime = start.atStartOfDay();
        Map<LocalDate, Long> durationDaily = toDurationMap(studySessionService.summarizeDailyDuration(userId, startDateTime));

        List<LocalDate> days = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            days.add(start.plusDays(i));
        }
        List<String> studyDates = days.stream().map(LocalDate::toString).toList();
        List<Double> studyHours = days.stream()
            .map(day -> {
                long seconds = durationDaily.getOrDefault(day, 0L);
                double hours = seconds / 3600d;
                return Math.round(hours * 10d) / 10d;
            })
            .toList();

        UserProfile profile = userProfileMapper.selectOne(new LambdaQueryWrapper<UserProfile>()
            .eq(UserProfile::getUserId, userId)
            .last("LIMIT 1"));
        double aiSessionRatio = profile != null && profile.getAiSessionRatio() != null ? profile.getAiSessionRatio() : 0d;
        int aiSessionCount = profile != null && profile.getAiSessionCount() != null ? profile.getAiSessionCount() : 0;
        List<String> topTags = profile != null ? parseStringArray(profile.getTopCourseTags()) : List.of();

        return new StudentDashboardStats(
            totalAssignments,
            submittedAssignments,
            gradedAssignments,
            pendingAssignments,
            submissionRate,
            gradedRate,
            studyDates,
            studyHours,
            aiSessionRatio,
            aiSessionCount,
            topTags
        );
    }

    /**
     * 统计近 7 天的报名、作业提交与批改趋势，并返回个人与同班平均学习进度。
     *
     * @param userId 当前登录用户 ID（可为 null）
     * @return 周趋势视图
     */
    public WeeklyTrendsView weeklyTrends(Long userId) {
        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(6);
        LocalDateTime startDateTime = start.atStartOfDay();

        Map<LocalDate, Long> enrollDaily = toDailyMap(enrollMapper.countDailySince(startDateTime));
        Map<LocalDate, Long> submissionDaily = toDailyMap(submissionMapper.countSubmittedDailySince(startDateTime));
        Map<LocalDate, Long> gradedDaily = toDailyMap(submissionMapper.countGradedDailySince(startDateTime));

        Map<LocalDate, Double> personalDaily = Map.of();
        Map<LocalDate, Double> cohortDaily = Map.of();
        if (userId != null) {
            personalDaily = toDailyAverageMap(progressMapper.averageProgressDailyForUser(userId, startDateTime));
            Set<Long> courseIds = enrollMapper.selectList(new LambdaQueryWrapper<Enroll>().eq(Enroll::getUserId, userId)).stream()
                .map(Enroll::getCourseId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
            if (!courseIds.isEmpty()) {
                cohortDaily = toDailyAverageMap(progressMapper.averageProgressDailyForCourses(courseIds, startDateTime));
            }
        }

        List<LocalDate> days = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            days.add(start.plusDays(i));
        }

        final Map<LocalDate, Double> personalDailyFinal = personalDaily;
        final Map<LocalDate, Double> cohortDailyFinal = cohortDaily;

        List<String> labels = days.stream().map(LocalDate::toString).toList();
        List<Long> enrollSeries = days.stream().map(day -> enrollDaily.getOrDefault(day, 0L)).toList();
        List<Long> submissionSeries = days.stream().map(day -> submissionDaily.getOrDefault(day, 0L)).toList();
        List<Long> gradedSeries = days.stream().map(day -> gradedDaily.getOrDefault(day, 0L)).toList();
        List<Double> personalSeries = days.stream()
            .map(day -> {
                Double value = personalDailyFinal.get(day);
                return value != null ? roundPercentage(value) : null;
            })
            .toList();
        List<Double> cohortSeries = days.stream()
            .map(day -> {
                Double value = cohortDailyFinal.get(day);
                return value != null ? roundPercentage(value) : null;
            })
            .toList();

        return new WeeklyTrendsView(
            labels,
            enrollSeries,
            submissionSeries,
            gradedSeries,
            personalSeries,
            cohortSeries
        );
    }

    // ---- 内部工具方法 ----

    List<String> parseStringArray(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {});
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    /**
     * 将数据库返回的按日计数列表转换为 {@code LocalDate -> Long} 形式，缺失日期默认为 0。
     */
    private Map<LocalDate, Long> toDailyMap(List<DailyCount> rows) {
        if (rows == null || rows.isEmpty()) {
            return Map.of();
        }
        return rows.stream().collect(Collectors.toMap(
            DailyCount::getStatDate,
            item -> item.getCount() == null ? 0L : item.getCount(),
            Long::sum
        ));
    }

    private Map<LocalDate, Long> toDurationMap(List<DailyDuration> rows) {
        if (rows == null || rows.isEmpty()) {
            return Map.of();
        }
        return rows.stream().collect(Collectors.toMap(
            DailyDuration::getStatDate,
            item -> item.getTotalSeconds() == null ? 0L : item.getTotalSeconds(),
            Long::sum
        ));
    }

    /**
     * 将按日平均值列表转换为 {@code LocalDate -> Double} 形式，缺失日期默认为 0。
     */
    private Map<LocalDate, Double> toDailyAverageMap(List<DailyAverage> rows) {
        if (rows == null || rows.isEmpty()) {
            return Map.of();
        }
        return rows.stream().collect(Collectors.toMap(
            DailyAverage::getStatDate,
            item -> item.getAvgValue() == null ? 0d : item.getAvgValue(),
            Double::sum
        ));
    }

    /**
     * 对百分比进行边界裁剪（0~100）并保留 1 位小数。
     */
    double roundPercentage(double value) {
        double bounded = Math.max(0d, Math.min(100d, value));
        return Math.round(bounded * 10d) / 10d;
    }
}
