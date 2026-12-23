package com.example.learning.modules.stats.service;

import com.example.learning.modules.classroom.entity.ClassActivityLog;
import com.example.learning.modules.classroom.entity.ClassMember;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassActivityLogMapper;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.example.learning.modules.profile.entity.UserProfile;
import com.example.learning.modules.profile.mapper.UserProfileMapper;
import com.example.learning.modules.profile.model.TeacherAlertSettings;
import com.example.learning.modules.stats.model.TeacherReport;
import com.example.learning.modules.stats.model.TeacherReportTrend;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.AssignmentAudit;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.AssignmentAuditMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import com.example.learning.modules.work.service.AssignmentService;
import com.example.learning.modules.work.service.AssignmentService.TeacherAssignmentView;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 教师报表子服务：负责教师运营报表、趋势数据等统计聚合。
 */
@Slf4j
@Service
public class TeacherReportSubService {

    private final CourseMapper courseMapper;
    private final ClassroomMapper classroomMapper;
    private final ClassMemberMapper classMemberMapper;
    private final ClassActivityLogMapper classActivityLogMapper;
    private final EnrollMapper enrollMapper;
    private final SubmissionMapper submissionMapper;
    private final AssignmentAuditMapper assignmentAuditMapper;
    private final AssignmentService assignmentService;
    private final StudySessionMapper studySessionMapper;
    private final UserProfileMapper userProfileMapper;
    private final UserService userService;
    private final TeacherAlertService teacherAlertService;
    private final TeacherAlertsSubService alertsSubService;

    public TeacherReportSubService(CourseMapper courseMapper,
                                  ClassroomMapper classroomMapper,
                                  ClassMemberMapper classMemberMapper,
                                  ClassActivityLogMapper classActivityLogMapper,
                                  EnrollMapper enrollMapper,
                                  SubmissionMapper submissionMapper,
                                  AssignmentAuditMapper assignmentAuditMapper,
                                  AssignmentService assignmentService,
                                  StudySessionMapper studySessionMapper,
                                  UserProfileMapper userProfileMapper,
                                  UserService userService,
                                  TeacherAlertService teacherAlertService,
                                  TeacherAlertsSubService alertsSubService) {
        this.courseMapper = courseMapper;
        this.classroomMapper = classroomMapper;
        this.classMemberMapper = classMemberMapper;
        this.classActivityLogMapper = classActivityLogMapper;
        this.enrollMapper = enrollMapper;
        this.submissionMapper = submissionMapper;
        this.assignmentAuditMapper = assignmentAuditMapper;
        this.assignmentService = assignmentService;
        this.studySessionMapper = studySessionMapper;
        this.userProfileMapper = userProfileMapper;
        this.userService = userService;
        this.teacherAlertService = teacherAlertService;
        this.alertsSubService = alertsSubService;
    }

    /**
     * 教师运营报表：返回课程/班级活跃度、AI 指标与风险学员等综合视图。
     */
    public TeacherReport teacherReport(Long teacherId, LocalDate start, LocalDate end) {
        if (teacherId == null) {
            return emptyReport();
        }
        DateRange range = resolveRange(start, end);

        List<Course> courses = courseMapper.selectList(new LambdaQueryWrapper<Course>()
            .eq(Course::getTeacherId, teacherId));
        List<Classroom> classrooms = classroomMapper.selectList(new LambdaQueryWrapper<Classroom>()
            .eq(Classroom::getTeacherId, teacherId));

        if (courses.isEmpty() && classrooms.isEmpty()) {
            return emptyReport();
        }

        Map<Long, Course> courseMap = courses.stream()
            .filter(course -> course.getId() != null)
            .collect(Collectors.toMap(Course::getId, course -> course));
        Map<Long, Classroom> classroomMap = classrooms.stream()
            .filter(cls -> cls.getId() != null)
            .collect(Collectors.toMap(Classroom::getId, cls -> cls));

        Set<Long> courseIds = new HashSet<>(courseMap.keySet());
        Set<Long> classIds = new HashSet<>(classroomMap.keySet());

        List<TeacherAssignmentView> assignmentViews = assignmentService.listTeachingAssignments(teacherId);
        Map<Long, TeacherAssignmentView> assignmentViewMap = assignmentViews.stream()
            .filter(view -> view.assignment() != null && view.assignment().getId() != null)
            .collect(Collectors.toMap(view -> view.assignment().getId(), view -> view));
        Set<Long> assignmentIds = new HashSet<>(assignmentViewMap.keySet());

        Map<Long, Long> classStudentCounts = collectClassStudentCounts(classIds);
        Map<Long, Long> courseEnrollCounts = collectCourseEnrollCounts(courseIds);

        Map<Long, Long> submissionCounts = new HashMap<>();
        Map<Long, Long> gradedCounts = new HashMap<>();
        Set<Long> activeCourseIds = new HashSet<>();
        Set<Long> activeClassIds = new HashSet<>();

        if (!assignmentIds.isEmpty()) {
            List<Submission> periodSubmissions = submissionMapper.selectList(new LambdaQueryWrapper<Submission>()
                .in(Submission::getAssignmentId, assignmentIds)
                .ge(Submission::getCreatedAt, range.startDateTime())
                .lt(Submission::getCreatedAt, range.endDateTime()));
            for (Submission submission : periodSubmissions) {
                submissionCounts.merge(submission.getAssignmentId(), 1L, Long::sum);
                TeacherAssignmentView view = assignmentViewMap.get(submission.getAssignmentId());
                if (view != null && view.assignment() != null) {
                    if (view.assignment().getCourseId() != null) {
                        activeCourseIds.add(view.assignment().getCourseId());
                    }
                    if (view.assignment().getClassId() != null) {
                        activeClassIds.add(view.assignment().getClassId());
                    }
                }
            }

            List<Submission> periodGraded = submissionMapper.selectList(new LambdaQueryWrapper<Submission>()
                .in(Submission::getAssignmentId, assignmentIds)
                .isNotNull(Submission::getGradedAt)
                .ge(Submission::getGradedAt, range.startDateTime())
                .lt(Submission::getGradedAt, range.endDateTime()));
            for (Submission submission : periodGraded) {
                gradedCounts.merge(submission.getAssignmentId(), 1L, Long::sum);
            }
        }

        if (!courseIds.isEmpty()) {
            activeCourseIds.addAll(studySessionMapper.findActiveCourseIds(
                courseIds, range.startDateTime(), range.endDateTime()));
        }

        List<ClassActivityLog> logs = List.of();
        if (!courseIds.isEmpty() || !classIds.isEmpty()) {
            LambdaQueryWrapper<ClassActivityLog> wrapper = new LambdaQueryWrapper<ClassActivityLog>()
                .ge(ClassActivityLog::getOccurredAt, range.startDateTime())
                .lt(ClassActivityLog::getOccurredAt, range.endDateTime());
            if (!classIds.isEmpty() && !courseIds.isEmpty()) {
                wrapper.and(w -> w.in(ClassActivityLog::getClassId, classIds)
                    .or()
                    .in(ClassActivityLog::getCourseId, courseIds));
            } else if (!classIds.isEmpty()) {
                wrapper.in(ClassActivityLog::getClassId, classIds);
            } else {
                wrapper.in(ClassActivityLog::getCourseId, courseIds);
            }
            logs = classActivityLogMapper.selectList(wrapper);
            for (ClassActivityLog log : logs) {
                if (log.getCourseId() != null) {
                    activeCourseIds.add(log.getCourseId());
                }
                if (log.getClassId() != null) {
                    activeClassIds.add(log.getClassId());
                }
            }
        }

        Map<Long, CourseAccumulator> courseAccumulators = new LinkedHashMap<>();
        courses.forEach(course -> courseAccumulators.put(course.getId(), new CourseAccumulator(course)));
        Map<Long, ClassAccumulator> classAccumulators = new LinkedHashMap<>();
        classrooms.forEach(cls -> classAccumulators.put(cls.getId(), new ClassAccumulator(cls)));

        long totalExpected = 0;
        long totalSubmitted = 0;

        for (TeacherAssignmentView view : assignmentViews) {
            if (view.assignment() == null || view.assignment().getId() == null) {
                continue;
            }
            Assignment assignment = view.assignment();
            Long assignmentId = assignment.getId();
            long expected = expectedSubmissions(assignment, classStudentCounts, courseEnrollCounts);
            long submitted = submissionCounts.getOrDefault(assignmentId, 0L);
            long graded = gradedCounts.getOrDefault(assignmentId, 0L);

            totalExpected += expected;
            totalSubmitted += submitted;

            CourseAccumulator courseAccumulator = courseAccumulators.computeIfAbsent(
                assignment.getCourseId(),
                id -> new CourseAccumulator(courseMap.get(id)));
            courseAccumulator.add(expected, submitted, graded);

            Long classId = assignment.getClassId();
            if (classId != null) {
                ClassAccumulator classAccumulator = classAccumulators.computeIfAbsent(
                    classId,
                    id -> new ClassAccumulator(classroomMap.get(id)));
                classAccumulator.add(expected, submitted);
            }
        }

        long auditedAssignments;
        long aiAssignments;
        long manualAssignments;
        double aiUsageRate;
        double avgScoreShift;
        List<Submission> scoredSubmissions = List.of();

        if (assignmentIds.isEmpty()) {
            auditedAssignments = 0;
            aiAssignments = 0;
            manualAssignments = 0;
            aiUsageRate = 0d;
            avgScoreShift = 0d;
        } else {
            List<AssignmentAudit> audits = assignmentAuditMapper.selectList(
                new LambdaQueryWrapper<AssignmentAudit>()
                    .in(AssignmentAudit::getAssignmentId, assignmentIds)
                    .ge(AssignmentAudit::getCreatedAt, range.startDateTime())
                    .lt(AssignmentAudit::getCreatedAt, range.endDateTime()));
            Set<Long> audited = new HashSet<>();
            Set<Long> ai = new HashSet<>();
            Set<Long> manual = new HashSet<>();
            double scoreShiftSum = 0d;
            int scoreShiftCount = 0;
            for (AssignmentAudit audit : audits) {
                audited.add(audit.getAssignmentId());
                if (Boolean.TRUE.equals(audit.getAiUsed())) {
                    ai.add(audit.getAssignmentId());
                } else {
                    manual.add(audit.getAssignmentId());
                }
                if (audit.getBeforeScore() != null && audit.getAfterScore() != null) {
                    scoreShiftSum += audit.getAfterScore().doubleValue() - audit.getBeforeScore().doubleValue();
                    scoreShiftCount++;
                }
            }
            auditedAssignments = audited.size();
            aiAssignments = ai.size();
            manualAssignments = manual.size();
            aiUsageRate = percentage(aiAssignments, auditedAssignments);
            avgScoreShift = scoreShiftCount > 0 ? Math.round((scoreShiftSum / scoreShiftCount) * 10d) / 10d : 0d;
            scoredSubmissions = submissionMapper.selectList(new LambdaQueryWrapper<Submission>()
                .in(Submission::getAssignmentId, assignmentIds)
                .isNotNull(Submission::getScore));
        }

        Map<String, Long> activityByType = logs.stream()
            .collect(Collectors.groupingBy(
                item -> item.getActivityType() != null ? item.getActivityType() : "UNKNOWN",
                Collectors.counting()));

        Map<Long, Long> classActivityCounts = logs.stream()
            .filter(item -> item.getClassId() != null)
            .collect(Collectors.groupingBy(ClassActivityLog::getClassId, Collectors.counting()));

        List<TeacherReport.ActivityHotspot> hotspots = activityByType.entrySet().stream()
            .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
            .limit(5)
            .map(entry -> new TeacherReport.ActivityHotspot(entry.getKey(), entry.getValue()))
            .toList();

        List<TeacherReport.CourseEngagement> courseEngagements = courseAccumulators.values().stream()
            .map(acc -> {
                Course course = acc.course;
                Long courseId = course != null ? course.getId() : null;
                String title = course != null && course.getTitle() != null ? course.getTitle() : "未命名课程";
                boolean active = courseId != null && activeCourseIds.contains(courseId);
                return new TeacherReport.CourseEngagement(
                    courseId,
                    title,
                    acc.assignments,
                    acc.submitted,
                    acc.graded,
                    percentage(acc.submitted, acc.expected),
                    active
                );
            })
            .sorted(Comparator.comparingDouble(TeacherReport.CourseEngagement::completionRate).reversed())
            .toList();

        List<TeacherReport.ClassEngagement> classEngagements = classAccumulators.values().stream()
            .map(acc -> {
                Classroom classroom = acc.classroom;
                Long classId = classroom != null ? classroom.getId() : null;
                String name = classroom != null && classroom.getName() != null ? classroom.getName() : "未命名班级";
                long activities = classId != null ? classActivityCounts.getOrDefault(classId, 0L) : 0L;
                return new TeacherReport.ClassEngagement(
                    classId,
                    name,
                    acc.assignments,
                    acc.submitted,
                    activities,
                    percentage(acc.submitted, acc.expected)
                );
            })
            .sorted(Comparator.comparingDouble(TeacherReport.ClassEngagement::completionRate).reversed())
            .toList();

        List<ClassMember> studentMembers = classIds.isEmpty() ? List.of()
            : classMemberMapper.selectList(new LambdaQueryWrapper<ClassMember>()
            .in(ClassMember::getClassId, classIds)
            .eq(ClassMember::getRole, "STUDENT"));
        Set<Long> studentIds = studentMembers.stream()
            .map(ClassMember::getUserId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());

        Map<Long, UserProfile> profileMap = studentIds.isEmpty() ? Map.of()
            : userProfileMapper.selectList(new LambdaQueryWrapper<UserProfile>()
                .in(UserProfile::getUserId, studentIds))
            .stream()
            .collect(Collectors.toMap(UserProfile::getUserId, profile -> profile));

        LocalDateTime riskCutoff = range.endDateTime().minusDays(14);
        Set<Long> riskStudentIds = new HashSet<>();
        for (Long studentId : studentIds) {
            UserProfile profile = profileMap.get(studentId);
            boolean risk = profile == null
                || profile.getLastActiveAt() == null
                || profile.getLastActiveAt().isBefore(riskCutoff)
                || (profile.getRiskFlags() != null && !profile.getRiskFlags().isBlank());
            if (risk) {
                riskStudentIds.add(studentId);
            }
        }

        Map<Long, User> riskUsers = riskStudentIds.isEmpty() ? Map.of()
            : userService.findByIds(riskStudentIds).stream()
            .collect(Collectors.toMap(User::getId, user -> user));

        List<TeacherReport.RiskStudent> riskStudents = riskStudentIds.stream()
            .map(id -> {
                UserProfile profile = profileMap.get(id);
                User user = riskUsers.get(id);
                LocalDateTime lastActive = profile != null ? profile.getLastActiveAt() : null;
                String nickname = user != null
                    ? (user.getNickname() != null ? user.getNickname() : user.getUsername())
                    : ("学员" + id);
                String flags = profile != null ? profile.getRiskFlags() : null;
                return new TeacherReport.RiskStudent(id, nickname, lastActive, flags);
            })
            .sorted(Comparator.comparing((TeacherReport.RiskStudent rs) ->
                rs.lastActiveAt() == null ? LocalDateTime.MIN : rs.lastActiveAt()))
            .toList();

        TeacherReport.TeacherReportSummary summary = new TeacherReport.TeacherReportSummary(
            courseIds.size(),
            activeCourseIds.size(),
            classIds.size(),
            activeClassIds.size(),
            percentage(totalSubmitted, totalExpected),
            aiUsageRate,
            studentIds.size(),
            riskStudents.size(),
            percentage(riskStudents.size(), Math.max(studentIds.size(), 1))
        );

        double avgScore = scoredSubmissions.stream()
            .filter(submission -> submission.getScore() != null)
            .mapToDouble(Submission::getScore)
            .average()
            .orElse(0);

        TeacherReport.AiInsight aiInsight = new TeacherReport.AiInsight(
            auditedAssignments,
            aiAssignments,
            manualAssignments,
            aiUsageRate,
            avgScoreShift,
            avgScore
        );

        TeacherAlertSettings alertSettings = alertsSubService.resolveAlertSettings(teacherId);
        teacherAlertService.publishAlerts(teacherId, summary, alertSettings);
        TeacherReport.AlertSettings alertSettingsView = new TeacherReport.AlertSettings(
            roundPercentage(alertSettings.getCompletionThreshold()),
            roundPercentage(alertSettings.getRiskThreshold())
        );

        return new TeacherReport(summary, courseEngagements, classEngagements, hotspots, aiInsight, alertSettingsView, riskStudents);
    }

    /**
     * 教师运营报表趋势：按日返回课堂活动、作业提交/批改与学习时长趋势。
     */
    public TeacherReportTrend teacherReportTrend(Long teacherId, LocalDate start, LocalDate end) {
        DateRange range = resolveRange(start, end);
        List<String> dates = enumerateDates(range.startDate(), range.endDate());

        if (teacherId == null) {
            return new TeacherReportTrend(dates, zeroSeries(dates.size()), zeroSeries(dates.size()),
                zeroSeries(dates.size()), zeroSeries(dates.size()));
        }

        List<Course> courses = courseMapper.selectList(new LambdaQueryWrapper<Course>()
            .eq(Course::getTeacherId, teacherId));
        List<Classroom> classrooms = classroomMapper.selectList(new LambdaQueryWrapper<Classroom>()
            .eq(Classroom::getTeacherId, teacherId));

        Set<Long> courseIds = courses.stream()
            .map(Course::getId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Set<Long> classIds = classrooms.stream()
            .map(Classroom::getId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());

        Set<Long> assignmentIds = assignmentService.listTeachingAssignments(teacherId).stream()
            .map(view -> view.assignment() != null ? view.assignment().getId() : null)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());

        Map<LocalDate, Long> submissionDaily = new HashMap<>();
        Map<LocalDate, Long> gradedDaily = new HashMap<>();
        Map<LocalDate, Long> activityDaily = new HashMap<>();
        Map<LocalDate, Long> studyDaily = new HashMap<>();

        if (!assignmentIds.isEmpty()) {
            List<Submission> submissions = submissionMapper.selectList(new LambdaQueryWrapper<Submission>()
                .in(Submission::getAssignmentId, assignmentIds)
                .ge(Submission::getCreatedAt, range.startDateTime())
                .lt(Submission::getCreatedAt, range.endDateTime()));
            for (Submission submission : submissions) {
                if (submission.getCreatedAt() != null) {
                    LocalDate date = submission.getCreatedAt().toLocalDate();
                    submissionDaily.merge(date, 1L, Long::sum);
                }
            }

            List<Submission> graded = submissionMapper.selectList(new LambdaQueryWrapper<Submission>()
                .in(Submission::getAssignmentId, assignmentIds)
                .isNotNull(Submission::getGradedAt)
                .ge(Submission::getGradedAt, range.startDateTime())
                .lt(Submission::getGradedAt, range.endDateTime()));
            for (Submission submission : graded) {
                if (submission.getGradedAt() != null) {
                    LocalDate date = submission.getGradedAt().toLocalDate();
                    gradedDaily.merge(date, 1L, Long::sum);
                }
            }
        }

        if (!courseIds.isEmpty() || !classIds.isEmpty()) {
            LambdaQueryWrapper<ClassActivityLog> wrapper = new LambdaQueryWrapper<ClassActivityLog>()
                .ge(ClassActivityLog::getOccurredAt, range.startDateTime())
                .lt(ClassActivityLog::getOccurredAt, range.endDateTime());
            if (!classIds.isEmpty() && !courseIds.isEmpty()) {
                wrapper.and(w -> w.in(ClassActivityLog::getClassId, classIds)
                    .or()
                    .in(ClassActivityLog::getCourseId, courseIds));
            } else if (!classIds.isEmpty()) {
                wrapper.in(ClassActivityLog::getClassId, classIds);
            } else if (!courseIds.isEmpty()) {
                wrapper.in(ClassActivityLog::getCourseId, courseIds);
            }
            List<ClassActivityLog> logs = classActivityLogMapper.selectList(wrapper);
            for (ClassActivityLog log : logs) {
                if (log.getOccurredAt() != null) {
                    LocalDate date = log.getOccurredAt().toLocalDate();
                    activityDaily.merge(date, 1L, Long::sum);
                }
            }
        }

        if (!courseIds.isEmpty()) {
            for (var day : studySessionMapper.sumDailyDurationByCourses(
                    courseIds, range.startDateTime(), range.endDateTime())) {
                studyDaily.merge(day.getStatDate(), day.getTotalSeconds(), Long::sum);
            }
        }

        List<Long> submissionsSeries = buildSeries(range.startDate(), range.endDate(), submissionDaily);
        List<Long> gradedSeries = buildSeries(range.startDate(), range.endDate(), gradedDaily);
        List<Long> activitiesSeries = buildSeries(range.startDate(), range.endDate(), activityDaily);
        List<Long> studySeries = buildSeries(range.startDate(), range.endDate(), studyDaily);

        return new TeacherReportTrend(dates, submissionsSeries, gradedSeries, activitiesSeries, studySeries);
    }

    private TeacherReport emptyReport() {
        TeacherReport.TeacherReportSummary summary = new TeacherReport.TeacherReportSummary(0, 0, 0, 0, 0, 0, 0, 0, 0);
        TeacherReport.AiInsight aiInsight = new TeacherReport.AiInsight(0, 0, 0, 0d, 0d, 0d);
        TeacherReport.AlertSettings alertSettings = new TeacherReport.AlertSettings(80, 30);
        return new TeacherReport(summary, List.of(), List.of(), List.of(), aiInsight, alertSettings, List.of());
    }

    private double percentage(long numerator, long denominator) {
        if (denominator <= 0) {
            return numerator > 0 ? 100d : 0d;
        }
        return roundPercentage((numerator * 100d) / denominator);
    }

    private List<String> enumerateDates(LocalDate start, LocalDate end) {
        List<String> labels = new ArrayList<>();
        LocalDate cursor = start;
        while (!cursor.isAfter(end)) {
            labels.add(cursor.toString());
            cursor = cursor.plusDays(1);
        }
        return labels;
    }

    private List<Long> buildSeries(LocalDate start, LocalDate end, Map<LocalDate, Long> source) {
        List<Long> result = new ArrayList<>();
        LocalDate cursor = start;
        while (!cursor.isAfter(end)) {
            result.add(source.getOrDefault(cursor, 0L));
            cursor = cursor.plusDays(1);
        }
        return result;
    }

    private List<Long> zeroSeries(int length) {
        List<Long> series = new ArrayList<>(length);
        for (int i = 0; i < length; i++) {
            series.add(0L);
        }
        return series;
    }

    private DateRange resolveRange(LocalDate start, LocalDate end) {
        LocalDate today = LocalDate.now();
        LocalDate resolvedEnd = end != null ? end : today;
        LocalDate resolvedStart = start != null ? start : resolvedEnd.minusDays(29);
        if (resolvedStart.isAfter(resolvedEnd)) {
            LocalDate tmp = resolvedStart;
            resolvedStart = resolvedEnd;
            resolvedEnd = tmp;
        }
        LocalDateTime startDateTime = resolvedStart.atStartOfDay();
        LocalDateTime endDateTime = resolvedEnd.plusDays(1).atStartOfDay();
        return new DateRange(resolvedStart, resolvedEnd, startDateTime, endDateTime);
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

    private record DateRange(LocalDate startDate,
                             LocalDate endDate,
                             LocalDateTime startDateTime,
                             LocalDateTime endDateTime) {
    }

    private static final class CourseAccumulator {
        private final Course course;
        private long assignments;
        private long expected;
        private long submitted;
        private long graded;

        private CourseAccumulator(Course course) {
            this.course = course;
        }

        private void add(long expected, long submitted, long graded) {
            this.assignments += 1;
            this.expected += Math.max(expected, 0);
            this.submitted += Math.max(submitted, 0);
            this.graded += Math.max(graded, 0);
        }
    }

    private static final class ClassAccumulator {
        private final Classroom classroom;
        private long assignments;
        private long expected;
        private long submitted;

        private ClassAccumulator(Classroom classroom) {
            this.classroom = classroom;
        }

        private void add(long expected, long submitted) {
            this.assignments += 1;
            this.expected += Math.max(expected, 0);
            this.submitted += Math.max(submitted, 0);
        }
    }
}
