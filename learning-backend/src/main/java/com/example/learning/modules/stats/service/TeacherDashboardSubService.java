package com.example.learning.modules.stats.service;

import com.example.learning.modules.classroom.entity.ClassMember;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.profile.entity.TeacherProfile;
import com.example.learning.modules.profile.mapper.TeacherProfileMapper;
import com.example.learning.modules.stats.model.ClassProgressStats;
import com.example.learning.modules.stats.model.TeacherDashboardStats;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.service.AssignmentService;
import com.example.learning.modules.work.service.AssignmentService.TeacherAssignmentView;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 教师仪表盘子服务：提供教师端仪表盘指标聚合。
 */
@Slf4j
@Service
public class TeacherDashboardSubService {

    private final ClassMemberMapper classMemberMapper;
    private final EnrollMapper enrollMapper;
    private final TeacherProfileMapper teacherProfileMapper;
    private final AssignmentService assignmentService;
    private final ObjectMapper objectMapper;

    public TeacherDashboardSubService(ClassMemberMapper classMemberMapper,
                                     EnrollMapper enrollMapper,
                                     TeacherProfileMapper teacherProfileMapper,
                                     AssignmentService assignmentService,
                                     ObjectMapper objectMapper) {
        this.classMemberMapper = classMemberMapper;
        this.enrollMapper = enrollMapper;
        this.teacherProfileMapper = teacherProfileMapper;
        this.assignmentService = assignmentService;
        this.objectMapper = objectMapper;
    }

    /**
     * 构建教师端仪表盘指标。
     */
    public TeacherDashboardStats teacherDashboard(Long teacherId) {
        List<TeacherAssignmentView> views = assignmentService.listTeachingAssignments(teacherId);
        if (views.isEmpty()) {
            return new TeacherDashboardStats(0, 0, 0, 0, 0, 0, List.of(), 0, List.of(), List.of());
        }

        Set<Long> classIds = views.stream()
            .map(view -> view.assignment().getClassId())
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Set<Long> courseIds = views.stream()
            .map(view -> view.assignment().getCourseId())
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());

        Map<Long, Long> classStudentCounts = collectClassStudentCounts(classIds);
        Map<Long, Long> courseEnrollCounts = collectCourseEnrollCounts(courseIds);

        Map<String, ClassAggregation> aggregations = new LinkedHashMap<>();
        long totalExpected = 0;
        long totalSubmitted = 0;
        long totalGraded = 0;

        for (TeacherAssignmentView view : views) {
            Assignment assignment = view.assignment();
            long expected = expectedSubmissions(assignment, classStudentCounts, courseEnrollCounts);
            long submitted = view.submissionCount();
            long graded = view.gradedCount();
            if (expected == 0 && submitted > 0) {
                expected = submitted;
            }

            Long classId = assignment.getClassId();
            Long courseId = assignment.getCourseId();
            String courseTitle = view.course() != null ? view.course().getTitle() : "课程#" + courseId;
            String key;
            String displayName;
            if (classId != null) {
                key = "class:" + classId;
                displayName = view.classroom() != null ? view.classroom().getName() : "班级#" + classId;
            } else {
                key = "course:" + courseId;
                displayName = courseTitle + "(未设置班级)";
            }
            ClassAggregation aggregation = aggregations.computeIfAbsent(
                key,
                k -> new ClassAggregation(classId, courseId, displayName, courseTitle)
            );
            aggregation.add(expected, submitted, graded);

            totalExpected += expected;
            totalSubmitted += submitted;
            totalGraded += graded;
        }

        List<ClassProgressStats> classStats = aggregations.values().stream()
            .map(aggregation -> {
                double classSubmissionRate = aggregation.expected == 0
                    ? 0
                    : roundPercentage(((double) aggregation.submitted / aggregation.expected) * 100);
                double classGradedRate = aggregation.submitted == 0
                    ? 0
                    : roundPercentage(((double) aggregation.graded / aggregation.submitted) * 100);
                return new ClassProgressStats(
                    aggregation.classId,
                    aggregation.courseId,
                    aggregation.name,
                    aggregation.courseTitle,
                    aggregation.assignments,
                    aggregation.expected,
                    aggregation.submitted,
                    aggregation.graded,
                    classSubmissionRate,
                    classGradedRate
                );
            })
            .toList();

        double overallSubmissionRate = totalExpected == 0
            ? 0
            : roundPercentage(((double) totalSubmitted / totalExpected) * 100);
        double overallGradedRate = totalSubmitted == 0
            ? 0
            : roundPercentage(((double) totalGraded / totalSubmitted) * 100);

        TeacherProfile profile = teacherProfileMapper.selectOne(new LambdaQueryWrapper<TeacherProfile>()
            .eq(TeacherProfile::getUserId, teacherId)
            .last("LIMIT 1"));
        double aiGradingRatio = profile != null && profile.getAiGradingRatio() != null ? profile.getAiGradingRatio() : 0d;
        ActivityRank activityRank = parseActivityRank(profile != null ? profile.getActiveClassRank() : null);

        return new TeacherDashboardStats(
            views.size(),
            totalExpected,
            totalSubmitted,
            totalGraded,
            overallSubmissionRate,
            overallGradedRate,
            classStats,
            aiGradingRatio,
            activityRank.top(),
            activityRank.cold()
        );
    }

    private ActivityRank parseActivityRank(String json) {
        if (!StringUtils.hasText(json)) {
            return ActivityRank.EMPTY;
        }
        try {
            Map<String, List<Long>> parsed = objectMapper.readValue(json, new TypeReference<Map<String, List<Long>>>() {
            });
            List<Long> top = parsed.getOrDefault("top", Collections.emptyList());
            List<Long> cold = parsed.getOrDefault("cold", Collections.emptyList());
            return new ActivityRank(top, cold);
        } catch (Exception e) {
            return ActivityRank.EMPTY;
        }
    }

    private Map<Long, Long> collectClassStudentCounts(Set<Long> classIds) {
        if (classIds == null || classIds.isEmpty()) {
            return Map.of();
        }
        return classMemberMapper.selectList(new LambdaQueryWrapper<ClassMember>()
                .in(ClassMember::getClassId, classIds)
                .eq(ClassMember::getRole, "STUDENT"))
            .stream()
            .collect(Collectors.groupingBy(ClassMember::getClassId, Collectors.counting()));
    }

    private Map<Long, Long> collectCourseEnrollCounts(Set<Long> courseIds) {
        if (courseIds == null || courseIds.isEmpty()) {
            return Map.of();
        }
        return enrollMapper.selectList(new LambdaQueryWrapper<Enroll>()
                .in(Enroll::getCourseId, courseIds))
            .stream()
            .collect(Collectors.groupingBy(Enroll::getCourseId, Collectors.counting()));
    }

    private long expectedSubmissions(Assignment assignment,
                                    Map<Long, Long> classStudentCounts,
                                    Map<Long, Long> courseEnrollCounts) {
        if (assignment.getClassId() != null) {
            return classStudentCounts.getOrDefault(assignment.getClassId(), 0L);
        }
        return courseEnrollCounts.getOrDefault(assignment.getCourseId(), 0L);
    }

    private double roundPercentage(double value) {
        double bounded = Math.max(0d, Math.min(100d, value));
        return Math.round(bounded * 10d) / 10d;
    }

    private record ActivityRank(List<Long> top, List<Long> cold) {
        private static final ActivityRank EMPTY = new ActivityRank(List.of(), List.of());
    }

    private static final class ClassAggregation {
        private final Long classId;
        private final Long courseId;
        private final String name;
        private final String courseTitle;
        private long assignments;
        private long expected;
        private long submitted;
        private long graded;

        private ClassAggregation(Long classId, Long courseId, String name, String courseTitle) {
            this.classId = classId;
            this.courseId = courseId;
            this.name = name;
            this.courseTitle = courseTitle;
        }

        private void add(long expected, long submitted, long graded) {
            this.assignments += 1;
            this.expected += Math.max(expected, 0);
            this.submitted += Math.max(submitted, 0);
            this.graded += Math.max(graded, 0);
        }
    }
}
