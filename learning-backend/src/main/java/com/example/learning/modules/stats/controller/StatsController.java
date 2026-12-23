package com.example.learning.modules.stats.controller;
import lombok.Data;

import com.example.learning.common.model.ApiResponse;
import com.example.learning.modules.stats.StatsAuthorizationService;
import com.example.learning.modules.stats.StatsService;
import com.example.learning.modules.stats.TeacherActivityService;
import com.example.learning.modules.analytics.model.TeacherInnovationEvaluationView;
import com.example.learning.modules.stats.model.CourseOverviewView;
import com.example.learning.modules.stats.model.CourseStatsView;
import com.example.learning.modules.stats.model.MyStatsView;
import com.example.learning.modules.stats.model.StudentOverviewView;
import com.example.learning.modules.stats.model.StudentDashboardStats;
import com.example.learning.modules.analytics.model.AiRerankSummary;
import com.example.learning.modules.stats.model.TeacherActivityItem;
import com.example.learning.modules.stats.model.TeacherReport;
import com.example.learning.modules.stats.model.TeacherDashboardStats;
import com.example.learning.modules.stats.model.TeacherReportTrend;
import com.example.learning.modules.stats.model.TeacherAlerts;
import com.example.learning.modules.stats.model.TeacherSectionStatView;
import com.example.learning.modules.stats.model.WeeklyTrendsView;
import com.example.learning.common.util.SecurityUtils;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.entity.Progress;
import com.example.learning.modules.learn.mapper.ProgressMapper;
import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.example.learning.modules.stats.model.DailyDuration;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 统计接口：对外提供课程、学习与作业等聚合数据，支持学生与教师仪表盘以及公共趋势。
 */
@RestController
@RequestMapping("/api")
public class StatsController {

    private final StatsService statsService;
    private final TeacherActivityService teacherActivityService;
    private final StatsAuthorizationService statsAuthorizationService;
    private final ClassMemberMapper classMemberMapper;
    private final CourseMapper courseMapper;
    private final SectionMapper sectionMapper;
    private final ProgressMapper progressMapper;
    private final StudySessionMapper studySessionMapper;
    private final UserService userService;

    public StatsController(StatsService statsService,
                           TeacherActivityService teacherActivityService,
                           StatsAuthorizationService statsAuthorizationService,
                           ClassMemberMapper classMemberMapper,
                           CourseMapper courseMapper,
                           SectionMapper sectionMapper,
                           ProgressMapper progressMapper,
                           StudySessionMapper studySessionMapper,
                           UserService userService) {
        this.statsService = statsService;
        this.teacherActivityService = teacherActivityService;
        this.statsAuthorizationService = statsAuthorizationService;
        this.classMemberMapper = classMemberMapper;
        this.courseMapper = courseMapper;
        this.sectionMapper = sectionMapper;
        this.progressMapper = progressMapper;
        this.studySessionMapper = studySessionMapper;
        this.userService = userService;
    }

    /**
     * 从认证信息中提取当前用户 ID。
     */

    /**
     * 学生概览：返回在学课程数、学习进度等基础数据。
     */
    @GetMapping("/stats/my")
    public ApiResponse<MyStatsView> my(Authentication authentication) {
        return ApiResponse.ok(statsService.myStats(SecurityUtils.currentUserId(authentication)));
    }

    /**
     * 单门课程的报名与完成情况。
     */
    @GetMapping("/stats/course/{id}")
    public ApiResponse<CourseStatsView> course(@PathVariable Long id, Authentication authentication) {
        Long userId = SecurityUtils.currentUserIdOrNull(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        return ApiResponse.ok(statsService.courseStats(id, userId, isAdmin));
    }

    /**
     * 课程列表概览：批量返回报名人数与完成率（按角色与课程发布状态过滤）。
     */
    @GetMapping("/stats/courses")
    public ApiResponse<List<CourseOverviewView>> courses(Authentication authentication) {
        Long userId = SecurityUtils.currentUserIdOrNull(authentication);
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        boolean isTeacher = SecurityUtils.hasAuthority(authentication, "TEACHER");
        return ApiResponse.ok(statsService.coursesOverview(userId, isTeacher, isAdmin));
    }

    /**
     * 学生仪表盘：展示作业提交量、学习时长等指标。
     */
    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/stats/student/dashboard")
    public ApiResponse<StudentDashboardStats> studentDashboard(Authentication authentication) {
        return ApiResponse.ok(statsService.studentDashboard(SecurityUtils.currentUserId(authentication)));
    }

    /**
     * 学生概览（兼容前端旧接口 /api/stats/overview）。
     */
    @PreAuthorize("hasAuthority('STUDENT')")
    @GetMapping("/stats/overview")
    public ApiResponse<StudentOverviewView> studentOverview(Authentication authentication) {
        StudentDashboardStats stats = statsService.studentDashboard(SecurityUtils.currentUserId(authentication));
        double totalHours = stats.studyHours() == null ? 0D : stats.studyHours().stream().mapToDouble(value -> value == null ? 0D : value).sum();
        StudentOverviewView payload = new StudentOverviewView(
            Math.max(0, (int) Math.round(totalHours > 0 ? 3 : 0)),
            (int) Math.round(totalHours * 60),
            Math.round(stats.submissionRate()),
            0
        );
        return ApiResponse.ok(payload);
    }

    /**
     * 教师仪表盘：汇总作业提交率、批改率以及班级明细。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/stats/teacher/dashboard")
    public ApiResponse<TeacherDashboardStats> teacherDashboard(Authentication authentication) {
        return ApiResponse.ok(statsService.teacherDashboard(SecurityUtils.currentUserId(authentication)));
    }

    /**
     * 教师运营报表：返回课程/班级活跃度、AI 指标与风险学员等综合视图。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/stats/teacher/report")
    public ApiResponse<TeacherReport> teacherReport(@RequestParam(value = "start", required = false)
                                                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
                                                    @RequestParam(value = "end", required = false)
                                                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
                                                    Authentication authentication) {
        return ApiResponse.ok(statsService.teacherReport(SecurityUtils.currentUserId(authentication), start, end));
    }

    /**
     * 教师运营报表趋势：按日返回课堂活动、作业提交/批改与学习时长趋势。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/stats/teacher/report/trends")
    public ApiResponse<TeacherReportTrend> teacherReportTrends(@RequestParam(value = "start", required = false)
                                                               @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
                                                               @RequestParam(value = "end", required = false)
                                                               @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
                                                               Authentication authentication) {
        return ApiResponse.ok(statsService.teacherReportTrend(SecurityUtils.currentUserId(authentication), start, end));
    }

    /**
     * 教师画像告警列表及阈值配置。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/stats/teacher/alerts")
    public ApiResponse<TeacherAlerts> teacherAlerts(@RequestParam(value = "limit", defaultValue = "8") int limit,
                                                    Authentication authentication) {
        return ApiResponse.ok(statsService.teacherAlerts(SecurityUtils.currentUserId(authentication), limit));
    }

    /**
     * 教师 AI 重排效果摘要。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/stats/teacher/ai-rerank")
    public ApiResponse<AiRerankSummary> teacherRerankSummary(@RequestParam(value = "days", defaultValue = "14") int days,
                                                             Authentication authentication) {
        return ApiResponse.ok(statsService.teacherRerankSummary(SecurityUtils.currentUserId(authentication), days));
    }

    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/stats/teacher/innovation-evaluation")
    public ApiResponse<TeacherInnovationEvaluationView> teacherInnovationEvaluation(
            @RequestParam(value = "start", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(value = "end", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            Authentication authentication) {
        return ApiResponse.ok(statsService.teacherInnovationEvaluation(SecurityUtils.currentUserId(authentication), start, end));
    }

    /**
     * 公共趋势接口：提供近 7 天报名、提交、批改数据。
     */
    @GetMapping("/stats/trends/weekly")
    public ApiResponse<WeeklyTrendsView> weeklyTrends(Authentication authentication) {
        return ApiResponse.ok(statsService.weeklyTrends(SecurityUtils.currentUserId(authentication)));
    }

    /**
     * 教师端活动流：聚合公告、作业等动态。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/teach/activity")
    public ApiResponse<List<TeacherActivityItem>> teacherActivity(@RequestParam(value = "type", required = false) TeacherActivityItem.ActivityType type,
                                                                  @RequestParam(value = "limit", defaultValue = "10") int limit,
                                                                  Authentication authentication) {
        return ApiResponse.ok(teacherActivityService.latestActivities(SecurityUtils.currentUserId(authentication), type, limit));
    }

    /**
     * 教师端章节完成率统计：返回各章节的完成率与难度评估。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/stats/teacher/sections")
    public ApiResponse<List<TeacherSectionStatView>> teacherSections(
            @RequestParam(value = "classId", required = false) Long classId,
            @RequestParam(value = "period", defaultValue = "week") String period,
            Authentication authentication) {
        return ApiResponse.ok(statsService.teacherSectionStats(SecurityUtils.currentUserId(authentication), classId, period));
    }

    /**
     * B1: 班级学习热力图 — 行=学生，列=章节，值=进度(0-100)。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/stats/teacher/class-heatmap")
    public ApiResponse<Map<String, Object>> classHeatmap(
            @RequestParam Long classId,
            @RequestParam(required = false) Long courseId,
            Authentication authentication) {

        statsAuthorizationService.assertCanReadClass(authentication, classId);
        if (courseId != null) {
            statsAuthorizationService.assertCanReadCourse(authentication, courseId);
        }

        List<Long> memberIds = classMemberMapper.listUserIdsByClassId(classId);
        if (memberIds.isEmpty()) {
            return ApiResponse.ok(Map.of("students", List.of(), "sections", List.of(), "matrix", List.of()));
        }

        List<Long> scopedCourseIds = scopedCourseIds(authentication, courseId);
        if (scopedCourseIds != null && scopedCourseIds.isEmpty()) {
            return ApiResponse.ok(Map.of("students", List.of(), "sections", List.of(), "matrix", List.of()));
        }

        LambdaQueryWrapper<Section> sectionQ = new LambdaQueryWrapper<Section>()
            .orderByAsc(Section::getSort);
        if (scopedCourseIds != null) sectionQ.in(Section::getCourseId, scopedCourseIds);
        List<Section> sections = sectionMapper.selectList(sectionQ);

        LambdaQueryWrapper<Progress> progressQ = new LambdaQueryWrapper<Progress>()
            .in(Progress::getUserId, memberIds);
        if (scopedCourseIds != null) progressQ.in(Progress::getCourseId, scopedCourseIds);
        List<Progress> progressList = progressMapper.selectList(progressQ);

        Map<Long, Map<Long, Integer>> idx = new HashMap<>();
        for (Progress p : progressList) {
            if (p.getSectionId() == null) continue;
            idx.computeIfAbsent(p.getUserId(), k -> new HashMap<>())
               .merge(p.getSectionId(), p.getProgress() == null ? 0 : p.getProgress(), Integer::max);
        }

        List<User> users = userService.findByIds(Set.copyOf(memberIds));
        Map<Long, String> userNames = users.stream().collect(
            Collectors.toMap(User::getId, u -> u.getNickname() != null ? u.getNickname() : u.getUsername()));

        List<String> studentNames = memberIds.stream()
            .map(id -> userNames.getOrDefault(id, "User#" + id)).toList();
        List<String> sectionTitles = sections.stream().map(Section::getTitle).toList();
        List<Long> sectionIds = sections.stream().map(Section::getId).toList();

        List<List<Integer>> matrix = new ArrayList<>();
        for (Long uid : memberIds) {
            List<Integer> row = new ArrayList<>();
            Map<Long, Integer> uMap = idx.getOrDefault(uid, Map.of());
            for (Long sid : sectionIds) {
                row.add(uMap.getOrDefault(sid, 0));
            }
            matrix.add(row);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("students", studentNames);
        result.put("sections", sectionTitles);
        result.put("matrix", matrix);
        return ApiResponse.ok(result);
    }

    /**
     * B2: 学生学习时间轴 — 按日返回学习分钟数。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/stats/teacher/student-timeline")
    public ApiResponse<List<Map<String, Object>>> studentTimeline(
            @RequestParam Long studentId,
            @RequestParam(defaultValue = "30") int days,
            Authentication authentication) {

        statsAuthorizationService.assertCanReadStudent(authentication, studentId);

        int calendarDays = Math.max(1, Math.min(days, 365));
        LocalDateTime start = LocalDate.now().minusDays(calendarDays - 1L).atStartOfDay();
        List<Long> scopedCourseIds = scopedCourseIds(authentication, null);
        if (scopedCourseIds != null && scopedCourseIds.isEmpty()) {
            return ApiResponse.ok(List.of());
        }
        List<DailyDuration> raw = scopedCourseIds == null
            ? studySessionMapper.sumDailyDurationForUser(studentId, start)
            : studySessionMapper.sumDailyDurationForUserByCourses(studentId, start, scopedCourseIds);
        List<Map<String, Object>> result = raw.stream().map(d -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("date", d.getStatDate().toString());
            item.put("minutes", d.getTotalSeconds() == null ? 0 : d.getTotalSeconds() / 60);
            return item;
        }).toList();
        return ApiResponse.ok(result);
    }

    private List<Long> scopedCourseIds(Authentication authentication, Long requestedCourseId) {
        if (requestedCourseId != null) {
            return List.of(requestedCourseId);
        }
        if (SecurityUtils.isAdmin(authentication)) {
            return null;
        }
        Long teacherId = SecurityUtils.currentUserId(authentication);
        return courseMapper.selectList(new LambdaQueryWrapper<Course>()
                .eq(Course::getTeacherId, teacherId))
            .stream()
            .map(Course::getId)
            .toList();
    }

    /**
     * B3: 课程完成漏斗图 — 每章节完成率。
     */
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    @GetMapping("/stats/teacher/completion-funnel")
    public ApiResponse<List<Map<String, Object>>> completionFunnel(
            @RequestParam Long courseId,
            Authentication authentication) {

        statsAuthorizationService.assertCanReadCourse(authentication, courseId);

        List<Section> sections = sectionMapper.selectList(
            new LambdaQueryWrapper<Section>()
                .eq(Section::getCourseId, courseId)
                .orderByAsc(Section::getSort));

        if (sections.isEmpty()) {
            return ApiResponse.ok(List.of());
        }

        List<Progress> progressList = progressMapper.selectList(
            new LambdaQueryWrapper<Progress>().eq(Progress::getCourseId, courseId));

        Map<Long, Long> completedBySection = progressList.stream()
            .filter(p -> p.getSectionId() != null && p.getProgress() != null && p.getProgress() >= 80)
            .collect(Collectors.groupingBy(Progress::getSectionId, Collectors.counting()));

        long totalStudents = progressList.stream()
            .map(Progress::getUserId).distinct().count();

        final long total = totalStudents;
        List<Map<String, Object>> result = sections.stream().map(sec -> {
            Map<String, Object> item = new LinkedHashMap<>();
            long completed = completedBySection.getOrDefault(sec.getId(), 0L);
            item.put("sectionId", sec.getId());
            item.put("sectionTitle", sec.getTitle());
            item.put("completed", completed);
            item.put("total", total);
            item.put("rate", total == 0 ? null : Math.round(completed * 100.0 / total));
            return item;
        }).toList();

        return ApiResponse.ok(result);
    }
}
