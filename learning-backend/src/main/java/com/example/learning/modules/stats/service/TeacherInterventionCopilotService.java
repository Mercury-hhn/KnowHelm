package com.example.learning.modules.stats.service;
import lombok.Data;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.ai.EvidenceChainService;
import com.example.learning.ai.EvidenceItem;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.model.KnowledgeMasteryCourseView;
import com.example.learning.modules.learn.service.KnowledgeMasteryService;
import com.example.learning.modules.profile.entity.UserProfile;
import com.example.learning.modules.profile.mapper.UserProfileMapper;
import com.example.learning.modules.stats.model.TeacherInterventionCopilotView;
import com.example.learning.modules.stats.model.TeacherReport;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 教师干预 Copilot：将风险学员转换为可执行建议。
 */
@Service
public class TeacherInterventionCopilotService {

    private final TeacherReportSubService teacherReportSubService;
    private final CourseMapper courseMapper;
    private final EnrollMapper enrollMapper;
    private final UserProfileMapper userProfileMapper;
    private final UserService userService;
    private final KnowledgeMasteryService knowledgeMasteryService;
    private final EvidenceChainService evidenceChainService;
    private final AdminSettingsService adminSettingsService;

    public TeacherInterventionCopilotService(TeacherReportSubService teacherReportSubService,
                                             CourseMapper courseMapper,
                                             EnrollMapper enrollMapper,
                                             UserProfileMapper userProfileMapper,
                                             UserService userService,
                                             KnowledgeMasteryService knowledgeMasteryService,
                                             EvidenceChainService evidenceChainService,
                                             AdminSettingsService adminSettingsService) {
        this.teacherReportSubService = teacherReportSubService;
        this.courseMapper = courseMapper;
        this.enrollMapper = enrollMapper;
        this.userProfileMapper = userProfileMapper;
        this.userService = userService;
        this.knowledgeMasteryService = knowledgeMasteryService;
        this.evidenceChainService = evidenceChainService;
        this.adminSettingsService = adminSettingsService;
    }

    public TeacherInterventionCopilotView build(Long teacherId, LocalDate start, LocalDate end, int limit) {
        TeacherReport report = teacherReportSubService.teacherReport(teacherId, start, end);
        List<TeacherReport.RiskStudent> riskStudents = report == null || report.riskStudents() == null
            ? List.of()
            : report.riskStudents();
        if (riskStudents.isEmpty()) {
            return new TeacherInterventionCopilotView(List.of());
        }

        List<Course> courses = courseMapper.selectList(new LambdaQueryWrapper<Course>()
            .eq(Course::getTeacherId, teacherId));
        Map<Long, Course> courseMap = new LinkedHashMap<>();
        for (Course course : courses) {
            if (course != null && course.getId() != null) {
                courseMap.put(course.getId(), course);
            }
        }
        Map<Long, Set<Long>> studentCourseIds = buildStudentCourseMap(courseMap.keySet());
        Map<Long, User> userMap = new HashMap<>();
        for (User user : userService.findByIds(riskStudents.stream().map(TeacherReport.RiskStudent::userId).toList())) {
            userMap.put(user.getId(), user);
        }

        List<TeacherInterventionCopilotView.InterventionItem> items = new ArrayList<>();
        for (TeacherReport.RiskStudent riskStudent : riskStudents) {
            if (items.size() >= Math.max(1, limit)) {
                break;
            }
            Long courseId = resolveCourseIdForStudent(riskStudent.userId(), studentCourseIds, courseMap.keySet());
            Course course = courseId == null ? null : courseMap.get(courseId);
            UserProfile profile = userProfileMapper.selectOne(new LambdaQueryWrapper<UserProfile>()
                .eq(UserProfile::getUserId, riskStudent.userId())
                .last("LIMIT 1"));
            List<String> weakPoints = resolveWeakPoints(riskStudent.userId(), courseId, profile);
            List<String> riskReasons = resolveRiskReasons(riskStudent, profile, weakPoints);
            List<String> actions = resolveActions(weakPoints);
            String messageTemplate = buildMessageTemplate(riskStudent.nickname(), course == null ? null : course.getTitle(), weakPoints);
            String query = String.join(" ", mergeForQuery(riskReasons, weakPoints));
            List<EvidenceItem> evidence = courseId != null && adminSettingsService.isAiEnabled()
                ? evidenceChainService.collectCourseEvidence(courseId, null, query)
                : List.of();
            User user = userMap.get(riskStudent.userId());
            String nickname = StringUtils.hasText(riskStudent.nickname())
                ? riskStudent.nickname()
                : user != null && StringUtils.hasText(user.getNickname()) ? user.getNickname() : "学员" + riskStudent.userId();

            items.add(new TeacherInterventionCopilotView.InterventionItem(
                riskStudent.userId(),
                nickname,
                riskStudent.lastActiveAt(),
                courseId,
                course == null ? "未定位课程" : course.getTitle(),
                riskReasons,
                weakPoints,
                actions,
                messageTemplate,
                evidence
            ));
        }
        return new TeacherInterventionCopilotView(items);
    }

    private Map<Long, Set<Long>> buildStudentCourseMap(Set<Long> teacherCourseIds) {
        Map<Long, Set<Long>> mapping = new HashMap<>();
        if (teacherCourseIds == null || teacherCourseIds.isEmpty()) {
            return mapping;
        }
        List<Enroll> enrollments = enrollMapper.selectList(new LambdaQueryWrapper<Enroll>()
            .in(Enroll::getCourseId, teacherCourseIds));
        for (Enroll enroll : enrollments) {
            mapping.computeIfAbsent(enroll.getUserId(), ignored -> new LinkedHashSet<>()).add(enroll.getCourseId());
        }
        return mapping;
    }

    private Long resolveCourseIdForStudent(Long userId, Map<Long, Set<Long>> studentCourseIds, Set<Long> teacherCourseIds) {
        Set<Long> courseIds = studentCourseIds.get(userId);
        if (courseIds != null && !courseIds.isEmpty()) {
            return courseIds.iterator().next();
        }
        return teacherCourseIds == null || teacherCourseIds.isEmpty() ? null : teacherCourseIds.iterator().next();
    }

    private List<String> resolveWeakPoints(Long userId, Long courseId, UserProfile profile) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        if (courseId != null) {
            KnowledgeMasteryCourseView mastery = knowledgeMasteryService.getCourseMastery(userId, courseId);
            mastery.points().stream()
                .sorted((left, right) -> Double.compare(left.masteryScore(), right.masteryScore()))
                .limit(3)
                .forEach(item -> result.add(item.name()));
        }
        if (profile != null && StringUtils.hasText(profile.getWeakTopics())) {
            for (String token : profile.getWeakTopics().replace("[", "").replace("]", "").replace("\"", "").split("[,;]")) {
                String normalized = token == null ? "" : token.trim();
                if (!normalized.isEmpty()) {
                    result.add(normalized);
                }
                if (result.size() >= 3) {
                    break;
                }
            }
        }
        return new ArrayList<>(result);
    }

    private List<String> resolveRiskReasons(TeacherReport.RiskStudent riskStudent, UserProfile profile, List<String> weakPoints) {
        LinkedHashSet<String> reasons = new LinkedHashSet<>();
        if (riskStudent.lastActiveAt() == null) {
            reasons.add("最近没有学习活跃记录");
        } else if (riskStudent.lastActiveAt().isBefore(LocalDateTime.now().minusDays(14))) {
            reasons.add("最近 14 天活跃度偏低");
        }
        if (profile != null && profile.getCompletionRate() != null && profile.getCompletionRate() < 60) {
            reasons.add("课程完成率低于 60%");
        }
        if (StringUtils.hasText(riskStudent.riskFlags())) {
            reasons.add("画像风险标记：" + riskStudent.riskFlags());
        }
        if (!weakPoints.isEmpty()) {
            reasons.add("薄弱知识点集中在：" + String.join("、", weakPoints));
        }
        if (reasons.isEmpty()) {
            reasons.add("需要教师主动跟进当前学习状态");
        }
        return new ArrayList<>(reasons);
    }

    private List<String> resolveActions(List<String> weakPoints) {
        List<String> actions = new ArrayList<>();
        if (!weakPoints.isEmpty()) {
            actions.add("先安排复习：" + String.join("、", weakPoints));
            actions.add("推送对应章节资源并要求 24 小时内完成回看");
        } else {
            actions.add("先确认当前卡点，再安排补学任务");
        }
        actions.add("本周内发起一次一对一跟进提醒");
        return actions;
    }

    private String buildMessageTemplate(String nickname, String courseTitle, List<String> weakPoints) {
        String learner = StringUtils.hasText(nickname) ? nickname : "同学";
        String course = StringUtils.hasText(courseTitle) ? courseTitle : "当前课程";
        String focus = weakPoints.isEmpty() ? "最近章节内容" : String.join("、", weakPoints);
        return "你好，" + learner + "。我注意到你在《" + course + "》中的学习节奏有些放缓，建议优先回看 " + focus
            + "，完成后再做一组针对性练习。如果你愿意，我可以帮你一起拆解当前最难的部分。";
    }

    private List<String> mergeForQuery(List<String> reasons, List<String> weakPoints) {
        LinkedHashSet<String> merged = new LinkedHashSet<>();
        if (reasons != null) {
            merged.addAll(reasons);
        }
        if (weakPoints != null) {
            merged.addAll(weakPoints);
        }
        return new ArrayList<>(merged);
    }
}
