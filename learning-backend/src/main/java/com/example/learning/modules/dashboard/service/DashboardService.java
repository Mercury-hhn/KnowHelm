package com.example.learning.modules.dashboard.service;

import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.dashboard.model.DashboardOverviewResponse;
import com.example.learning.modules.dashboard.model.DashboardOverviewResponse.*;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.common.exception.BizException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Dashboard Service
 * 仪表板服务 - 聚合各模块数据提供概览
 */
@Service
public class DashboardService {

    private final Clock clock = Clock.systemDefaultZone();
    private final CourseMapper courseMapper;
    private final EnrollMapper enrollMapper;
    private final AssignmentMapper assignmentMapper;
    private final StudySessionMapper studySessionMapper;

    public DashboardService(CourseMapper courseMapper,
                           EnrollMapper enrollMapper,
                           AssignmentMapper assignmentMapper,
                           StudySessionMapper studySessionMapper) {
        this.courseMapper = courseMapper;
        this.enrollMapper = enrollMapper;
        this.assignmentMapper = assignmentMapper;
        this.studySessionMapper = studySessionMapper;
    }

    /**
     * 获取仪表板完整概览数据
     */
    public DashboardOverviewResponse getDashboardOverview(Long userId) {
        return DashboardOverviewResponse.builder()
                .stats(getStats(userId))
                .todayCourses(getTodayCourses(userId))
                .todos(getTodos(userId))
                .chartData(getChartData(userId))
                .recentCourses(getRecentCourses(userId))
                .build();
    }

    /**
     * 获取统计数据
     */
    public StatsData getStats(Long userId) {
        // Query real data from database
        int pendingAssignments = assignmentMapper.countPendingByUserId(userId);
        Double courseProgress = enrollMapper.averageProgressByUser(userId);

        LocalDate today = LocalDate.now(clock);
        LocalDateTime currentStart = today.minusDays(6).atStartOfDay();
        LocalDateTime currentEnd = today.plusDays(1).atStartOfDay();
        LocalDateTime previousStart = today.minusDays(13).atStartOfDay();
        LocalDateTime previousEnd = today.minusDays(6).atStartOfDay();
        Double currentWeekMinutes = studySessionMapper.sumMinutesBetween(userId, currentStart, currentEnd);
        Double previousWeekMinutes = studySessionMapper.sumMinutesBetween(userId, previousStart, previousEnd);
        Integer currentRank = studySessionMapper.findGlobalRankBetween(userId, currentStart, currentEnd);
        Integer previousRank = studySessionMapper.findGlobalRankBetween(userId, previousStart, previousEnd);

        return StatsData.builder()
                .studyHours(currentWeekMinutes != null ? currentWeekMinutes / 60.0 : 0.0)
                .studyHoursChange(percentChange(currentWeekMinutes, previousWeekMinutes))
                .pendingAssignments(pendingAssignments)
                .pendingAssignmentsChange(null)
                .courseProgress(courseProgress)
                .courseProgressChange(null)
                .ranking(currentRank)
                .rankingChange(previousRank != null && currentRank != null ? previousRank - currentRank : null)
                .build();
    }

    /**
     * 获取今日课程安排
     */
    public List<TodayCourseData> getTodayCourses(Long userId) {
        // The current schema has no timetable entity. Return the honest empty state
        // instead of presenting enrolled courses as scheduled lessons.
        return List.of();
    }

    /**
     * 获取待办事项列表
     */
    public List<TodoData> getTodos(Long userId) {
        return getTodos(userId, 10);
    }

    public List<TodoData> getTodos(Long userId, int limit) {
        requireRange(limit, 1, 50, "limit");
        // Query real pending assignments from database
        List<TodoData> todos = assignmentMapper.selectPendingTodos(userId, limit);

        // Calculate urgency based on deadline
        LocalDateTime currentTime = LocalDateTime.now(clock);
        LocalDate now = currentTime.toLocalDate();
        todos.forEach(todo -> {
            if (todo.getDeadline() != null) {
                LocalDate deadline = LocalDate.parse(todo.getDeadline());
                long daysUntil = ChronoUnit.DAYS.between(now, deadline);

                if (todo.getDueAt() != null && todo.getDueAt().isBefore(currentTime)) {
                    todo.setUrgency("overdue");
                } else if (daysUntil == 0) {
                    todo.setUrgency("urgent-today");
                } else if (daysUntil <= 2) {
                    todo.setUrgency("urgent-soon");
                } else {
                    todo.setUrgency("upcoming");
                }
            }
        });

        return todos;
    }

    /**
     * 获取图表数据
     */
    public ChartData getChartData(Long userId) {
        return getChartData(userId, 7);
    }

    public ChartData getChartData(Long userId, int days) {
        requireRange(days, 1, 90, "days");
        // Query real weekly study hours from database
        List<ChartData.WeeklyStudyHour> weeklyHours = new ArrayList<>();
        LocalDate today = LocalDate.now(clock);

        for (int i = days - 1; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            Double hours = studySessionMapper.sumMinutesByDate(userId, date);
            weeklyHours.add(ChartData.WeeklyStudyHour.builder()
                    .date(date)
                    .hours(hours != null ? hours / 60.0 : 0.0)
                    .build());
        }

        // Query real course completion statistics
        List<ChartData.CourseCompletion> completions = enrollMapper.countCoursesByStatus(userId);

        return ChartData.builder()
                .weeklyStudyHours(weeklyHours)
                .courseCompletion(completions)
                .build();
    }

    /**
     * 获取最近访问课程
     */
    public List<RecentCourseData> getRecentCourses(Long userId) {
        return getRecentCourses(userId, 6);
    }

    public List<RecentCourseData> getRecentCourses(Long userId, int limit) {
        requireRange(limit, 1, 50, "limit");
        // Query user's enrolled courses, ordered by last access time
        List<Course> courses = courseMapper.selectRecentlyAccessedByUserId(userId, limit);

        return courses.stream()
                .map(course -> RecentCourseData.builder()
                        .id(course.getId())
                        .name(course.getTitle())
                        .teacherName(course.getTeacherName() != null ? course.getTeacherName() : "未知教师")
                        .coverUrl(course.getCover())
                        .progress(enrollMapper.calculateProgress(userId, course.getId()))
                        .studentCount(course.getEnrollCount())
                        .isNew(isNewCourse(course.getCreatedAt()))
                        .build())
                .collect(java.util.stream.Collectors.toList());
    }

    /**
     * 判断是否为新课程（7天内创建）
     */
    private boolean isNewCourse(LocalDateTime createdAt) {
        if (createdAt == null) return false;
        LocalDateTime now = LocalDateTime.now(clock);
        return !createdAt.isAfter(now) && !createdAt.isBefore(now.minusDays(7));
    }

    /**
     * 标记待办事项为完成
     */
    public void completeTodo(Long userId, Long todoId) {
        if (assignmentMapper.countTodoAccess(userId, todoId) == 0) {
            throw new BizException(404, "待办事项不存在或无权操作");
        }
        throw new BizException(409, "请前往作业页面提交，首页不能将未提交作业标记为完成");
    }

    private void requireRange(int value, int min, int max, String name) {
        if (value < min || value > max) {
            throw new BizException(400, name + "需在" + min + "到" + max + "之间");
        }
    }

    private Double percentChange(Double current, Double previous) {
        double currentValue = current == null ? 0.0 : current;
        double previousValue = previous == null ? 0.0 : previous;
        if (previousValue <= 0.0) {
            return null;
        }
        return Math.round(((currentValue - previousValue) / previousValue) * 1000.0) / 10.0;
    }
}
