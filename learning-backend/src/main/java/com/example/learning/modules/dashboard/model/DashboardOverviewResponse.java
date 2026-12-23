package com.example.learning.modules.dashboard.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Dashboard Overview Response
 * 仪表板概览响应 - 聚合所有仪表板数据
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DashboardOverviewResponse {
    private StatsData stats;
    private List<TodayCourseData> todayCourses;
    private List<TodoData> todos;
    private ChartData chartData;
    private List<RecentCourseData> recentCourses;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class StatsData {
        private Double studyHours;
        private Double studyHoursChange;
        private Integer pendingAssignments;
        private Integer pendingAssignmentsChange;
        private Double courseProgress;
        private Double courseProgressChange;
        private Integer ranking;
        private Integer rankingChange;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TodayCourseData {
        private Long id;
        private String name;
        private String teacherName;
        private String time;
        private String location;
        private String status; // completed, active, upcoming
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TodoData {
        private Long id;
        private Long courseId;
        private String name;
        private String type; // assignment, quiz, discussion, exam
        private String deadline;
        private LocalDateTime dueAt;
        private String urgency; // overdue, urgent-today, urgent-soon, upcoming
        private Boolean completed;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChartData {
        private List<WeeklyStudyHour> weeklyStudyHours;
        private List<CourseCompletion> courseCompletion;

        @Data
        @Builder
        @NoArgsConstructor
        @AllArgsConstructor
        public static class WeeklyStudyHour {
            private LocalDate date;
            private Double hours;
        }

        @Data
        @Builder
        @NoArgsConstructor
        @AllArgsConstructor
        public static class CourseCompletion {
            private String name;
            private Integer value;
        }
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public static class RecentCourseData {
        private Long id;
        private String name;
        private String teacherName;
        private String coverUrl;
        private Integer progress;
        private Integer studentCount;
        private Boolean isNew;
    }
}
