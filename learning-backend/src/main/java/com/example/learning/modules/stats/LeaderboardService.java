package com.example.learning.modules.stats;

import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.ProgressMapper;
import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.example.learning.modules.stats.model.HeatmapDayView;
import com.example.learning.modules.stats.model.HeatmapView;
import com.example.learning.modules.stats.model.KnowledgeRadarView;
import com.example.learning.modules.stats.model.LeaderboardEntryView;
import com.example.learning.modules.stats.model.LeaderboardResponseView;
import com.example.learning.modules.stats.model.UserMetricValue;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 排行榜服务。
 */
@Service
public class LeaderboardService {

    private static final LocalDateTime DEFAULT_START = LocalDateTime.of(2000, 1, 1, 0, 0);

    private final StudySessionMapper studySessionMapper;
    private final ProgressMapper progressMapper;
    private final SubmissionMapper submissionMapper;
    private final EnrollMapper enrollMapper;
    private final UserMapper userMapper;
    private final ClassMemberMapper classMemberMapper;

    public LeaderboardService(StudySessionMapper studySessionMapper,
                              ProgressMapper progressMapper,
                              SubmissionMapper submissionMapper,
                              EnrollMapper enrollMapper,
                              UserMapper userMapper,
                              ClassMemberMapper classMemberMapper) {
        this.studySessionMapper = studySessionMapper;
        this.progressMapper = progressMapper;
        this.submissionMapper = submissionMapper;
        this.enrollMapper = enrollMapper;
        this.userMapper = userMapper;
        this.classMemberMapper = classMemberMapper;
    }

    /**
     * 获取全局排行榜。
     */
    public LeaderboardResponseView getGlobalLeaderboard(String period, String metric, Long currentUserId) {
        PeriodWindow window = resolvePeriodWindow(period);
        List<LeaderboardEntryView> rankings = buildRankings(metric, "global", null, window, currentUserId);
        return new LeaderboardResponseView(rankings, findCurrentUser(rankings));
    }

    /**
     * 获取班级排行榜。
     */
    public LeaderboardResponseView getClassLeaderboard(Long classId, String period, String metric, Long currentUserId) {
        PeriodWindow window = resolvePeriodWindow(period);
        List<LeaderboardEntryView> rankings = buildRankings(metric, "class", classId, window, currentUserId);
        return new LeaderboardResponseView(rankings, findCurrentUser(rankings));
    }

    /**
     * 获取课程排行榜。
     */
    public LeaderboardResponseView getCourseLeaderboard(Long courseId, String period, String metric, Long currentUserId) {
        PeriodWindow window = resolvePeriodWindow(period);
        List<LeaderboardEntryView> rankings = buildRankings(metric, "course", courseId, window, currentUserId);
        return new LeaderboardResponseView(rankings, findCurrentUser(rankings));
    }

    /**
     * 获取学习热力图数据。
     */
    public HeatmapView getHeatmapData(Long userId, int year) {
        List<HeatmapDayView> data = new ArrayList<>();
        LocalDate start = LocalDate.of(year, 1, 1);
        LocalDate end = LocalDate.of(year, 12, 31);
        LocalDate today = LocalDate.now();
        LocalDate lastDay = year == today.getYear() ? today : end;

        Map<LocalDate, Long> secondsMap = studySessionMapper.sumDailyDurationForUser(userId, start.atStartOfDay()).stream()
            .filter(item -> item.getStatDate() != null && !item.getStatDate().isBefore(start) && !item.getStatDate().isAfter(lastDay))
            .collect(Collectors.toMap(item -> item.getStatDate(), item -> item.getTotalSeconds() == null ? 0L : item.getTotalSeconds(), Long::sum));

        for (LocalDate date = start; !date.isAfter(lastDay); date = date.plusDays(1)) {
            int minutes = (int) Math.round((secondsMap.getOrDefault(date, 0L)) / 60.0);
            int level = resolveHeatLevel(minutes);
            data.add(new HeatmapDayView(date.toString(), minutes, level));
        }

        return new HeatmapView(data, year);
    }

    /**
     * 获取知识点雷达图数据。
     */
    public KnowledgeRadarView getKnowledgeRadar(Long userId, Long courseId) {
        Collection<Long> comparisonUsers = courseId != null ? enrollMapper.listUserIdsByCourseId(courseId) : null;
        if (comparisonUsers != null && comparisonUsers.isEmpty()) {
            comparisonUsers = List.of(userId);
        }

        double progress = clampPercentage(progressMapper.averageProgressForUser(userId, courseId));
        double avgProgress = clampPercentage(progressMapper.averageProgressForUsers(comparisonUsers, courseId));
        double hours = normalizeHours(safeDouble(studySessionMapper.sumHoursForUser(userId, courseId)));
        double avgHours = normalizeHours(safeDouble(studySessionMapper.averageHoursForUsers(comparisonUsers, courseId)));
        double score = clampPercentage(submissionMapper.averageScoreForUser(userId, courseId));
        double avgScore = clampPercentage(submissionMapper.averageScoreForUsers(comparisonUsers, courseId, null));

        long tracked = safeLong(progressMapper.countTrackedRecords(userId, courseId));
        long completed = safeLong(progressMapper.countCompletedRecords(userId, courseId));
        double completionRate = tracked == 0 ? 0D : (completed * 100.0 / tracked);
        double avgCompletionRate = clampPercentage(progressMapper.averageCompletionRateForUsers(comparisonUsers, courseId));

        LocalDateTime end = LocalDate.now().plusDays(1).atStartOfDay();
        LocalDateTime start = end.minusDays(30);
        double consistency = normalizeDays((double) safeLong(studySessionMapper.countActiveDaysForUserBetween(userId, start, end)));
        double avgConsistency = normalizeDays(safeDouble(studySessionMapper.averageActiveDaysForUsersBetween(comparisonUsers, start, end)));

        List<String> labels = Arrays.asList("基础概念", "核心技能", "高级应用", "实践能力", "学习稳定性");
        List<Integer> userData = Arrays.asList(
            toPercent(progress),
            toPercent(hours),
            toPercent(score),
            toPercent(completionRate),
            toPercent(consistency)
        );
        List<Integer> avgData = Arrays.asList(
            toPercent(avgProgress),
            toPercent(avgHours),
            toPercent(avgScore),
            toPercent(avgCompletionRate),
            toPercent(avgConsistency)
        );
        return new KnowledgeRadarView(labels, userData, avgData);
    }

    private List<LeaderboardEntryView> buildRankings(String metric,
                                                     String scope,
                                                     Long scopeId,
                                                     PeriodWindow window,
                                                     Long currentUserId) {
        List<UserMetricValue> currentMetrics = loadMetricValues(metric, scope, scopeId, window.currentStart(), window.currentEnd());
        if (currentMetrics.isEmpty()) {
            return List.of();
        }

        Map<Long, Double> previousMap = window.hasTrend()
            ? toMetricMap(loadMetricValues(metric, scope, scopeId, window.previousStart(), window.previousEnd()))
            : Map.of();

        List<Long> userIds = currentMetrics.stream()
            .map(UserMetricValue::getUserId)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        Map<Long, User> userMap = userIds.isEmpty()
            ? Map.of()
            : userMapper.selectBatchIds(userIds).stream().collect(Collectors.toMap(User::getId, user -> user));

        List<UserMetricValue> sorted = currentMetrics.stream()
            .filter(item -> item.getUserId() != null)
            .sorted((a, b) -> Double.compare(safeDouble(b.getValue()), safeDouble(a.getValue())))
            .toList();

        List<LeaderboardEntryView> rankings = new ArrayList<>(sorted.size());
        for (int i = 0; i < sorted.size(); i++) {
            UserMetricValue metricValue = sorted.get(i);
            User user = userMap.get(metricValue.getUserId());
            double currentValue = safeDouble(metricValue.getValue());
            rankings.add(new LeaderboardEntryView(
                metricValue.getUserId(),
                resolveDisplayName(user, metricValue.getUserId()),
                user != null ? user.getAvatar() : null,
                (int) Math.round(currentValue),
                i + 1,
                calculateTrend(currentValue, previousMap.get(metricValue.getUserId()), window.hasTrend()),
                Objects.equals(metricValue.getUserId(), currentUserId)
            ));
        }
        return rankings;
    }

    private List<UserMetricValue> loadMetricValues(String metric,
                                                   String scope,
                                                   Long scopeId,
                                                   LocalDateTime start,
                                                   LocalDateTime end) {
        String resolvedMetric = metric == null ? "duration" : metric;
        return switch (resolvedMetric) {
            case "progress" -> loadProgressValues(scope, scopeId, start, end);
            case "score" -> loadScoreValues(scope, scopeId, start, end);
            default -> loadDurationValues(scope, scopeId, start, end);
        };
    }

    private List<UserMetricValue> loadDurationValues(String scope, Long scopeId, LocalDateTime start, LocalDateTime end) {
        if ("course".equals(scope) && scopeId != null) {
            return studySessionMapper.sumDurationMinutesByCourseUsers(scopeId, start, end);
        }
        if ("class".equals(scope) && scopeId != null) {
            List<Long> userIds = classMemberMapper.listStudentUserIdsByClassId(scopeId);
            if (userIds == null || userIds.isEmpty()) {
                return List.of();
            }
            return studySessionMapper.sumDurationMinutesByUserIds(userIds, start, end);
        }
        return studySessionMapper.sumDurationMinutesByUser(start, end);
    }

    private List<UserMetricValue> loadProgressValues(String scope, Long scopeId, LocalDateTime start, LocalDateTime end) {
        if ("course".equals(scope) && scopeId != null) {
            return progressMapper.averageProgressByCourseUsers(scopeId, start, end);
        }
        if ("class".equals(scope) && scopeId != null) {
            List<Long> userIds = classMemberMapper.listStudentUserIdsByClassId(scopeId);
            if (userIds == null || userIds.isEmpty()) {
                return List.of();
            }
            return progressMapper.averageProgressByUserIds(userIds, start, end);
        }
        return progressMapper.averageProgressByUser(start, end);
    }

    private List<UserMetricValue> loadScoreValues(String scope, Long scopeId, LocalDateTime start, LocalDateTime end) {
        if ("course".equals(scope) && scopeId != null) {
            return submissionMapper.averageScoreByCourseUsers(scopeId, start, end);
        }
        if ("class".equals(scope) && scopeId != null) {
            return submissionMapper.averageScoreByClassUsers(scopeId, start, end);
        }
        return submissionMapper.averageScoreByUser(start, end);
    }

    private Map<Long, Double> toMetricMap(List<UserMetricValue> items) {
        Map<Long, Double> result = new HashMap<>();
        for (UserMetricValue item : items) {
            if (item.getUserId() == null) {
                continue;
            }
            result.put(item.getUserId(), safeDouble(item.getValue()));
        }
        return result;
    }

    private PeriodWindow resolvePeriodWindow(String period) {
        // Calendar-day windows include today without overlapping the comparison period.
        LocalDateTime now = LocalDate.now().plusDays(1).atStartOfDay();
        return switch (period) {
            case "weekly" -> new PeriodWindow(now.minusWeeks(1), now, now.minusWeeks(2), now.minusWeeks(1), true);
            case "monthly" -> new PeriodWindow(now.minusMonths(1), now, now.minusMonths(2), now.minusMonths(1), true);
            default -> new PeriodWindow(DEFAULT_START, now, null, null, false);
        };
    }

    private int resolveHeatLevel(int minutes) {
        if (minutes <= 0) {
            return 0;
        }
        if (minutes < 30) {
            return 1;
        }
        if (minutes < 60) {
            return 2;
        }
        if (minutes < 120) {
            return 3;
        }
        return 4;
    }

    private int calculateTrend(double currentValue, Double previousValue, boolean hasTrend) {
        if (!hasTrend) {
            return 0;
        }
        double previous = safeDouble(previousValue);
        if (previous <= 0) {
            return currentValue > 0 ? 100 : 0;
        }
        double ratio = ((currentValue - previous) / previous) * 100.0;
        return (int) Math.max(-99, Math.min(999, Math.round(ratio)));
    }

    private String resolveDisplayName(User user, Long userId) {
        if (user == null) {
            return "用户#" + userId;
        }
        if (user.getNickname() != null && !user.getNickname().isBlank()) {
            return user.getNickname();
        }
        if (user.getUsername() != null && !user.getUsername().isBlank()) {
            return user.getUsername();
        }
        return "用户#" + userId;
    }

    private double normalizeHours(Double hours) {
        return Math.min(100D, safeDouble(hours) * 10D);
    }

    private double normalizeDays(Double days) {
        return Math.min(100D, (safeDouble(days) / 15D) * 100D);
    }

    private double clampPercentage(Double value) {
        return Math.max(0D, Math.min(100D, safeDouble(value)));
    }

    private int toPercent(double value) {
        return (int) Math.round(Math.max(0D, Math.min(100D, value)));
    }

    private double safeDouble(Double value) {
        return value == null ? 0D : value;
    }

    private long safeLong(Long value) {
        return value == null ? 0L : value;
    }

    private LeaderboardEntryView findCurrentUser(List<LeaderboardEntryView> rankings) {
        if (rankings == null || rankings.isEmpty()) {
            return null;
        }
        return rankings.stream().filter(LeaderboardEntryView::isCurrentUser).findFirst().orElse(null);
    }

    private record PeriodWindow(LocalDateTime currentStart,
                                LocalDateTime currentEnd,
                                LocalDateTime previousStart,
                                LocalDateTime previousEnd,
                                boolean hasTrend) {
    }
}
