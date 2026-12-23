package com.example.learning.modules.stats;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.analytics.entity.AiRerankMetric;
import com.example.learning.modules.analytics.entity.InnovationMetricEvent;
import com.example.learning.modules.analytics.mapper.AiRerankMetricMapper;
import com.example.learning.modules.analytics.mapper.InnovationMetricEventMapper;
import com.example.learning.modules.analytics.service.AiRerankMetricService;
import com.example.learning.modules.analytics.service.InnovationMetricService;
import com.example.learning.modules.classroom.entity.ClassActivityLog;
import com.example.learning.modules.classroom.entity.ClassMember;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassActivityLogMapper;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.cms.entity.Notice;
import com.example.learning.modules.cms.mapper.NoticeMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.entity.StudySession;
import com.example.learning.modules.learn.entity.StudySessionStatus;
import com.example.learning.modules.learn.entity.Progress;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.ProgressMapper;
import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.example.learning.modules.profile.entity.TeacherProfile;
import com.example.learning.modules.profile.entity.UserProfile;
import com.example.learning.modules.profile.mapper.TeacherProfileMapper;
import com.example.learning.modules.profile.mapper.UserProfileMapper;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.AssignmentAudit;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.AssignmentAuditMapper;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.hamcrest.Matchers.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * StatsController 端到端测试：验证统计接口在典型场景下的返回数据。
 * 覆盖学生概览、课程概览、趋势数据、学生/教师仪表盘等核心能力。
 */
public class StatsControllerTest extends AbstractIntegrationTest {

    @Autowired
    private ProgressMapper progressMapper;

    @Autowired
    private AssignmentMapper assignmentMapper;

    @Autowired
    private EnrollMapper enrollMapper;

    @Autowired
    private SubmissionMapper submissionMapper;

    @Autowired
    private ClassroomMapper classroomMapper;

    @Autowired
    private CourseMapper courseMapper;

    @Autowired
    private SectionMapper sectionMapper;

    @Autowired
    private ClassMemberMapper classMemberMapper;

    @Autowired
    private NoticeMapper noticeMapper;

    @Autowired
    private AssignmentAuditMapper assignmentAuditMapper;

    @Autowired
    private ClassActivityLogMapper classActivityLogMapper;

    @Autowired
    private StudySessionMapper studySessionMapper;

    @Autowired
    private UserProfileMapper userProfileMapper;

    @Autowired
    private TeacherProfileMapper teacherProfileMapper;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private AiRerankMetricService aiRerankMetricService;

    @Autowired
    private AiRerankMetricMapper aiRerankMetricMapper;

    @Autowired
    private InnovationMetricService innovationMetricService;

    @Autowired
    private InnovationMetricEventMapper innovationMetricEventMapper;

    @Test
    @WithMockUser(username = "4", authorities = "STUDENT")
    @Transactional
    void myStats() throws Exception {
        ensureUser(2L, "stats_teacher", "TEACHER");
        ensureUser(4L, "stats_student", "STUDENT");
        Course course = createCourse(2L, "Recorded progress sample");
        createEnrollment(4L, course.getId());
        Section section = createSection(course.getId(), "Recorded section", 1);
        createProgress(4L, course.getId(), section.getId(), 40);
        mockMvc.perform(get("/api/stats/my"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.enrolled").isNumber())
            .andExpect(jsonPath("$.data.averageProgress",
                allOf(greaterThanOrEqualTo(0.0), lessThanOrEqualTo(100.0))))
            .andExpect(jsonPath("$.data.cohortAverageProgress",
                allOf(greaterThanOrEqualTo(0.0), lessThanOrEqualTo(100.0))));
    }

    @Test
    @WithMockUser(username = "4", authorities = "STUDENT")
    @Transactional
    void courseStats() throws Exception {
        ensureUser(2L, "stats_teacher", "TEACHER");
        ensureUser(4L, "stats_student", "STUDENT");
        Course course = createCourse(2L, "Course stats sample");
        createEnrollment(4L, course.getId());
        mockMvc.perform(get("/api/stats/course/" + course.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.enrollCount").isNumber());
    }

    @Test
    @WithMockUser(username = "4", authorities = "STUDENT")
    @Transactional
    void weeklyTrends() throws Exception {
        mockMvc.perform(get("/api/stats/trends/weekly"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.dates.length()").value(7))
            .andExpect(jsonPath("$.data.dates").isArray())
            .andExpect(jsonPath("$.data.enroll").isArray())
            .andExpect(jsonPath("$.data.submission").isArray())
            .andExpect(jsonPath("$.data.graded").isArray())
            .andExpect(jsonPath("$.data.personalProgress").isArray())
            .andExpect(jsonPath("$.data.cohortProgress").isArray());
    }

    @Test
    @WithMockUser(username = "4", authorities = "STUDENT")
    @Transactional
    void studentDashboard() throws Exception {
        ensureUser(2L, "stats_teacher", "TEACHER");
        ensureUser(4L, "stats_student", "STUDENT");
        Course course = createCourse(2L, "Student Dashboard Course");
        createEnrollment(4L, course.getId());

        Assignment pending = new Assignment();
        pending.setCourseId(course.getId());
        pending.setTitle("Pending Homework");
        pending.setCreatedAt(LocalDateTime.now());
        assignmentMapper.insert(pending);

        mockMvc.perform(get("/api/stats/student/dashboard"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalAssignments").isNumber())
            .andExpect(jsonPath("$.data.submittedAssignments").isNumber())
            .andExpect(jsonPath("$.data.pendingAssignments").isNumber())
            .andExpect(jsonPath("$.data.submissionRate",
                allOf(greaterThanOrEqualTo(0.0), lessThanOrEqualTo(100.0))))
            .andExpect(jsonPath("$.data.studyDates").isArray())
            .andExpect(jsonPath("$.data.studyHours").isArray());
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    @Transactional
    void teacherDashboard() throws Exception {
        ensureUser(2L, "stats_teacher", "TEACHER");
        ensureUser(4L, "stats_student", "STUDENT");
        Course course = createCourse(2L, "Teacher Dashboard Course");

        Classroom classroom = new Classroom();
        classroom.setName("Class A");
        classroom.setCode("CLA100");
        classroom.setTeacherId(2L);
        classroom.setCreatedAt(LocalDateTime.now());
        classroomMapper.insert(classroom);

        ClassMember studentMember = new ClassMember();
        studentMember.setClassId(classroom.getId());
        studentMember.setUserId(4L);
        studentMember.setRole("STUDENT");
        studentMember.setJoinedAt(LocalDateTime.now());
        classMemberMapper.insert(studentMember);

        Assignment classAssignment = new Assignment();
        classAssignment.setCourseId(course.getId());
        classAssignment.setClassId(classroom.getId());
        classAssignment.setTitle("Class Task");
        classAssignment.setCreatedAt(LocalDateTime.now());
        assignmentMapper.insert(classAssignment);

        Submission classSubmission = new Submission();
        classSubmission.setAssignmentId(classAssignment.getId());
        classSubmission.setUserId(4L);
        classSubmission.setContent("Answer");
        classSubmission.setCreatedAt(LocalDateTime.now());
        submissionMapper.insert(classSubmission);

        Assignment gradedAssignment = new Assignment();
        gradedAssignment.setCourseId(course.getId());
        gradedAssignment.setClassId(classroom.getId());
        gradedAssignment.setTitle("Graded Task");
        gradedAssignment.setCreatedAt(LocalDateTime.now());
        assignmentMapper.insert(gradedAssignment);

        Submission gradedSubmission = new Submission();
        gradedSubmission.setAssignmentId(gradedAssignment.getId());
        gradedSubmission.setUserId(4L);
        gradedSubmission.setContent("Answer");
        gradedSubmission.setScore(95);
        gradedSubmission.setCreatedAt(LocalDateTime.now());
        gradedSubmission.setGradedAt(LocalDateTime.now());
        submissionMapper.insert(gradedSubmission);

        mockMvc.perform(get("/api/stats/teacher/dashboard"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalAssignments", greaterThanOrEqualTo(2)))
            .andExpect(jsonPath("$.data.classes").isArray())
            .andExpect(jsonPath("$.data.classes[*].name", hasItem("Class A")))
            .andExpect(jsonPath("$.data.classes[?(@.name=='Class A')].submissionRate", hasItem(greaterThanOrEqualTo(50.0))))
            .andExpect(jsonPath("$.data.classes[?(@.name=='Class A')].gradedRate", hasItem(greaterThanOrEqualTo(50.0))))
            .andExpect(jsonPath("$.data.overallSubmissionRate",
                allOf(greaterThanOrEqualTo(0.0), lessThanOrEqualTo(100.0))))
            .andExpect(jsonPath("$.data.overallGradedRate",
                allOf(greaterThanOrEqualTo(0.0), lessThanOrEqualTo(100.0))));
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    @Transactional
    void teacherActivityFeed() throws Exception {
        ensureUser(2L, "stats_teacher", "TEACHER");
        ensureUser(3L, "stats_admin", "ADMIN");
        ensureUser(4L, "stats_student", "STUDENT");
        Course course = createCourse(2L, "Teacher Activity Course");

        Notice notice = new Notice();
        notice.setTitle("系统维护");
        notice.setContent("本周末凌晨进行系统更新。");
        notice.setCreatedAt(LocalDateTime.now().minusHours(2));
        notice.setCreatedBy(3L);
        noticeMapper.insert(notice);

        Assignment pendingAssignment = new Assignment();
        pendingAssignment.setCourseId(course.getId());
        pendingAssignment.setTitle("章节测验");
        pendingAssignment.setCreatedAt(LocalDateTime.now().minusHours(1));
        pendingAssignment.setDeadline(LocalDateTime.now().plusDays(3));
        assignmentMapper.insert(pendingAssignment);

        Submission ungradedSubmission = new Submission();
        ungradedSubmission.setAssignmentId(pendingAssignment.getId());
        ungradedSubmission.setUserId(4L);
        ungradedSubmission.setContent("答案草稿");
        ungradedSubmission.setCreatedAt(LocalDateTime.now().minusMinutes(30));
        submissionMapper.insert(ungradedSubmission);

        Assignment dueSoonAssignment = new Assignment();
        dueSoonAssignment.setCourseId(course.getId());
        dueSoonAssignment.setTitle("实验报告");
        dueSoonAssignment.setCreatedAt(LocalDateTime.now().minusDays(1));
        dueSoonAssignment.setDeadline(LocalDateTime.now().plusHours(12));
        assignmentMapper.insert(dueSoonAssignment);

        mockMvc.perform(get("/api/teach/activity").param("limit", "6"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isArray())
            .andExpect(jsonPath("$.data[?(@.type=='NOTICE')]").isNotEmpty())
            .andExpect(jsonPath("$.data[?(@.type=='ASSIGNMENT_DEADLINE')]").isNotEmpty());
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    @Transactional
    void teacherReport() throws Exception {
        ensureUser(2L, "stats_teacher", "TEACHER");
        ensureUser(4L, "stats_student", "STUDENT");
        Course course = createCourse(2L, "Teacher Report Course");
        createEnrollment(4L, course.getId());

        Classroom classroom = new Classroom();
        classroom.setName("运营班级");
        classroom.setCode("OPS101");
        classroom.setTeacherId(2L);
        classroom.setCreatedAt(LocalDateTime.now());
        classroomMapper.insert(classroom);

        ClassMember member = new ClassMember();
        member.setClassId(classroom.getId());
        member.setUserId(4L);
        member.setRole("STUDENT");
        member.setJoinedAt(LocalDateTime.now().minusDays(40));
        classMemberMapper.insert(member);

        teacherProfileMapper.delete(new LambdaQueryWrapper<TeacherProfile>()
            .eq(TeacherProfile::getUserId, 2L));
        TeacherProfile teacherProfile = new TeacherProfile();
        teacherProfile.setUserId(2L);
        teacherProfile.setAlerts("{\"completionThreshold\":75,\"riskThreshold\":40}");
        teacherProfile.setCreatedAt(LocalDateTime.now().minusDays(60));
        teacherProfile.setUpdatedAt(LocalDateTime.now().minusDays(60));
        teacherProfileMapper.insert(teacherProfile);

        Assignment assignment = new Assignment();
        assignment.setCourseId(course.getId());
        assignment.setClassId(classroom.getId());
        assignment.setTitle("运营作业");
        assignment.setCreatedAt(LocalDateTime.now().minusDays(2));
        assignment.setDeadline(LocalDateTime.now().plusDays(3));
        assignmentMapper.insert(assignment);

        Submission submission = new Submission();
        submission.setAssignmentId(assignment.getId());
        submission.setUserId(4L);
        submission.setContent("作业答案");
        submission.setCreatedAt(LocalDateTime.now().minusDays(1));
        submissionMapper.insert(submission);

        submission.setScore(88);
        submission.setGradedAt(LocalDateTime.now().minusHours(12));
        submissionMapper.updateById(submission);

        AssignmentAudit aiAudit = new AssignmentAudit();
        aiAudit.setAssignmentId(assignment.getId());
        aiAudit.setSubmissionId(submission.getId());
        aiAudit.setOperatorId(2L);
        aiAudit.setAction("GRADE_AI");
        aiAudit.setSource("AI");
        aiAudit.setBeforeScore(BigDecimal.valueOf(80));
        aiAudit.setAfterScore(BigDecimal.valueOf(88));
        aiAudit.setMessage("AI 首次评分");
        aiAudit.setAiUsed(true);
        aiAudit.setCreatedAt(LocalDateTime.now().minusHours(11));
        assignmentAuditMapper.insert(aiAudit);

        AssignmentAudit manualAudit = new AssignmentAudit();
        manualAudit.setAssignmentId(assignment.getId());
        manualAudit.setSubmissionId(submission.getId());
        manualAudit.setOperatorId(2L);
        manualAudit.setAction("GRADE_MANUAL");
        manualAudit.setSource("MANUAL");
        manualAudit.setBeforeScore(BigDecimal.valueOf(88));
        manualAudit.setAfterScore(BigDecimal.valueOf(92));
        manualAudit.setMessage("教师调整评分");
        manualAudit.setAiUsed(false);
        manualAudit.setCreatedAt(LocalDateTime.now().minusHours(10));
        assignmentAuditMapper.insert(manualAudit);

        ClassActivityLog activityLog = new ClassActivityLog();
        activityLog.setClassId(classroom.getId());
        activityLog.setCourseId(course.getId());
        activityLog.setUserId(2L);
        activityLog.setActivityType("ASSIGNMENT_PENDING");
        activityLog.setTitle("待批改提醒");
        activityLog.setSummary("仍有作业未批改");
        activityLog.setImportance(2);
        activityLog.setOccurredAt(LocalDateTime.now().minusHours(9));
        classActivityLogMapper.insert(activityLog);

        StudySession session = new StudySession();
        session.setUserId(4L);
        session.setCourseId(course.getId());
        session.setSource("course");
        session.setStatus(StudySessionStatus.COMPLETED);
        session.setStartAt(LocalDateTime.now().minusHours(3));
        session.setEndAt(LocalDateTime.now().minusHours(2));
        session.setDurationSeconds(3600);
        studySessionMapper.insert(session);

        userProfileMapper.delete(new LambdaQueryWrapper<UserProfile>()
            .eq(UserProfile::getUserId, 4L));
        UserProfile profile = new UserProfile();
        profile.setUserId(4L);
        profile.setLastActiveAt(LocalDateTime.now().minusDays(20));
        profile.setRiskFlags("inactive");
        profile.setCreatedAt(LocalDateTime.now().minusDays(30));
        profile.setUpdatedAt(LocalDateTime.now().minusDays(20));
        userProfileMapper.insert(profile);

        LocalDate start = LocalDate.now().minusDays(7);
        LocalDate end = LocalDate.now();

        mockMvc.perform(get("/api/stats/teacher/report")
                .param("start", start.toString())
                .param("end", end.toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.summary.totalCourses").value(greaterThanOrEqualTo(1)))
            .andExpect(jsonPath("$.data.summary.activeCourses").value(greaterThanOrEqualTo(1)))
            .andExpect(jsonPath("$.data.aiInsights.aiAssignments").value(greaterThanOrEqualTo(1)))
            .andExpect(jsonPath("$.data.aiInsights.averageScoreShift").isNumber())
            .andExpect(jsonPath("$.data.alertSettings.completionThreshold").value(closeTo(75.0, 0.1)))
            .andExpect(jsonPath("$.data.alertSettings.riskThreshold").value(closeTo(40.0, 0.1)))
            .andExpect(jsonPath("$.data.riskStudents").isArray());

        var alerts = classActivityLogMapper.selectList(new LambdaQueryWrapper<ClassActivityLog>()
            .eq(ClassActivityLog::getUserId, 2L)
            .likeRight(ClassActivityLog::getActivityType, "ALERT_"));
        assertThat(alerts)
            .anyMatch(log -> "ALERT_COMPLETION".equals(log.getActivityType())
                || "ALERT_RISK".equals(log.getActivityType()));
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    @Transactional
    void teacherReportTrends() throws Exception {
        ensureUser(2L, "stats_teacher", "TEACHER");
        ensureUser(4L, "stats_student", "STUDENT");
        Course course = createCourse(2L, "Teacher Report Trends Course");

        Assignment assignment = new Assignment();
        assignment.setCourseId(course.getId());
        assignment.setTitle("趋势作业");
        assignment.setCreatedAt(LocalDateTime.now().minusDays(3));
        assignmentMapper.insert(assignment);

        Submission submission = new Submission();
        submission.setAssignmentId(assignment.getId());
        submission.setUserId(4L);
        submission.setContent("趋势提交");
        submission.setCreatedAt(LocalDateTime.now().minusDays(2));
        submission.setGradedAt(LocalDateTime.now().minusDays(1));
        submissionMapper.insert(submission);

        ClassActivityLog activityLog = new ClassActivityLog();
        activityLog.setCourseId(course.getId());
        activityLog.setUserId(2L);
        activityLog.setActivityType("NOTICE");
        activityLog.setTitle("课堂通知");
        activityLog.setSummary("趋势测试");
        activityLog.setImportance(1);
        activityLog.setOccurredAt(LocalDateTime.now().minusDays(1));
        classActivityLogMapper.insert(activityLog);

        StudySession session = new StudySession();
        session.setUserId(4L);
        session.setCourseId(course.getId());
        session.setStatus(StudySessionStatus.COMPLETED);
        session.setStartAt(LocalDateTime.now().minusDays(2).withHour(10));
        session.setEndAt(LocalDateTime.now().minusDays(2).withHour(11));
        session.setDurationSeconds(3600);
        studySessionMapper.insert(session);

        LocalDate start = LocalDate.now().minusDays(5);
        LocalDate end = LocalDate.now();

        mockMvc.perform(get("/api/stats/teacher/report/trends")
                .param("start", start.toString())
                .param("end", end.toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.dates").isArray())
            .andExpect(jsonPath("$.data.submissions").isArray())
            .andExpect(jsonPath("$.data.graded").isArray())
            .andExpect(jsonPath("$.data.activities").isArray())
            .andExpect(jsonPath("$.data.studySeconds").isArray());
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    @Transactional
    void teacherAlertsEndpointReturnsSettingsAndLatestAlerts() throws Exception {
        ensureUser(2L, "stats_teacher", "TEACHER");

        teacherProfileMapper.delete(new LambdaQueryWrapper<TeacherProfile>()
            .eq(TeacherProfile::getUserId, 2L));
        TeacherProfile profile = new TeacherProfile();
        profile.setUserId(2L);
        profile.setAlerts("{\"completionThreshold\":70,\"riskThreshold\":45}");
        profile.setCreatedAt(LocalDateTime.now().minusDays(5));
        profile.setUpdatedAt(LocalDateTime.now().minusDays(5));
        teacherProfileMapper.insert(profile);

        classActivityLogMapper.delete(new LambdaQueryWrapper<ClassActivityLog>()
            .eq(ClassActivityLog::getUserId, 2L)
            .likeRight(ClassActivityLog::getActivityType, "ALERT_"));

        ClassActivityLog earlier = new ClassActivityLog();
        earlier.setUserId(2L);
        earlier.setActivityType("ALERT_COMPLETION");
        earlier.setTitle("Completion warning");
        earlier.setSummary("Completion rate below threshold");
        earlier.setImportance(3);
        earlier.setOccurredAt(LocalDateTime.now().minusHours(4));
        earlier.setCreatedAt(LocalDateTime.now().minusHours(4));
        classActivityLogMapper.insert(earlier);

        ClassActivityLog latest = new ClassActivityLog();
        latest.setUserId(2L);
        latest.setActivityType("ALERT_RISK");
        latest.setTitle("Risk warning");
        latest.setSummary("Risk ratio exceeded");
        latest.setImportance(4);
        latest.setOccurredAt(LocalDateTime.now().minusHours(1));
        latest.setCreatedAt(LocalDateTime.now().minusHours(1));
        classActivityLogMapper.insert(latest);

        mockMvc.perform(get("/api/stats/teacher/alerts").param("limit", "5"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.settings.completionThreshold").value(closeTo(70.0, 0.1)))
            .andExpect(jsonPath("$.data.settings.riskThreshold").value(closeTo(45.0, 0.1)))
            .andExpect(jsonPath("$.data.alerts").isArray())
            .andExpect(jsonPath("$.data.alerts.length()").value(2))
            .andExpect(jsonPath("$.data.alerts[0].type").value("ALERT_RISK"));
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    @Transactional
    void teacherCopilot() throws Exception {
        mockMvc.perform(get("/api/stats/teacher/copilot").param("limit", "3"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items").isArray());
    }

    @Test
    @WithMockUser(username = "9201", authorities = "TEACHER")
    @Transactional
    void teacherScopedStatsRejectCrossTeacherClassStudentAndCourse() throws Exception {
        ensureUser(9201L, "stats_scope_teacher_a", "TEACHER");
        ensureUser(9202L, "stats_scope_teacher_b", "TEACHER");
        ensureUser(9203L, "stats_scope_student_b", "STUDENT");
        Course foreignCourse = createCourse(9202L, "Stats Scope Foreign Course");
        Classroom foreignClass = createClassroom(9202L, "Stats Scope Foreign Class");
        createClassMember(foreignClass.getId(), 9203L);
        createEnrollment(9203L, foreignCourse.getId());

        mockMvc.perform(get("/api/stats/teacher/class-heatmap")
                .param("classId", foreignClass.getId().toString()))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(get("/api/stats/teacher/student-timeline")
                .param("studentId", "9203"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value(403));

        mockMvc.perform(get("/api/stats/teacher/completion-funnel")
                .param("courseId", foreignCourse.getId().toString()))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    @WithMockUser(username = "9301", authorities = "ADMIN")
    @Transactional
    void adminCanReadTeacherScopedStatsGlobally() throws Exception {
        ensureUser(9301L, "stats_scope_admin", "ADMIN");
        ensureUser(9302L, "stats_scope_teacher", "TEACHER");
        ensureUser(9303L, "stats_scope_student", "STUDENT");
        Course course = createCourse(9302L, "Stats Scope Admin Course");
        Classroom classroom = createClassroom(9302L, "Stats Scope Admin Class");
        createClassMember(classroom.getId(), 9303L);
        createEnrollment(9303L, course.getId());

        mockMvc.perform(get("/api/stats/teacher/class-heatmap")
                .param("classId", classroom.getId().toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.students").isArray());

        mockMvc.perform(get("/api/stats/teacher/student-timeline")
                .param("studentId", "9303"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isArray());

        mockMvc.perform(get("/api/stats/teacher/completion-funnel")
                .param("courseId", course.getId().toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isArray());
    }

    @Test
    @WithMockUser(username = "9401", authorities = "TEACHER")
    @Transactional
    void teacherClassHeatmapWithoutCourseIdExcludesForeignCourseProgress() throws Exception {
        ensureUser(9401L, "stats_mixed_teacher_a", "TEACHER");
        ensureUser(9402L, "stats_mixed_teacher_b", "TEACHER");
        ensureUser(9403L, "stats_mixed_student", "STUDENT");
        Course ownCourse = createCourse(9401L, "Stats Mixed Own Course");
        Course foreignCourse = createCourse(9402L, "Stats Mixed Foreign Course");
        Classroom ownClass = createClassroom(9401L, "Stats Mixed Class");
        createClassMember(ownClass.getId(), 9403L);
        createEnrollment(9403L, ownCourse.getId());
        createEnrollment(9403L, foreignCourse.getId());
        Section ownSection = createSection(ownCourse.getId(), "Own Authorized Section", 1);
        Section foreignSection = createSection(foreignCourse.getId(), "Foreign Leaked Section", 2);
        createProgress(9403L, ownCourse.getId(), ownSection.getId(), 40);
        createProgress(9403L, foreignCourse.getId(), foreignSection.getId(), 99);

        mockMvc.perform(get("/api/stats/teacher/class-heatmap")
                .param("classId", ownClass.getId().toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.sections", hasItem("Own Authorized Section")))
            .andExpect(jsonPath("$.data.sections", not(hasItem("Foreign Leaked Section"))))
            .andExpect(jsonPath("$.data.matrix[0]", hasItem(40)))
            .andExpect(jsonPath("$.data.matrix[0]", not(hasItem(99))));
    }

    @Test
    @WithMockUser(username = "9501", authorities = "TEACHER")
    @Transactional
    void teacherStudentTimelineExcludesForeignCourseSessions() throws Exception {
        ensureUser(9501L, "stats_timeline_teacher_a", "TEACHER");
        ensureUser(9502L, "stats_timeline_teacher_b", "TEACHER");
        ensureUser(9503L, "stats_timeline_student", "STUDENT");
        Course ownCourse = createCourse(9501L, "Stats Timeline Own Course");
        Course foreignCourse = createCourse(9502L, "Stats Timeline Foreign Course");
        Classroom ownClass = createClassroom(9501L, "Stats Timeline Class");
        createClassMember(ownClass.getId(), 9503L);
        createEnrollment(9503L, ownCourse.getId());
        createEnrollment(9503L, foreignCourse.getId());
        createStudySession(9503L, ownCourse.getId(), 1_800);
        createStudySession(9503L, foreignCourse.getId(), 5_400);

        mockMvc.perform(get("/api/stats/teacher/student-timeline")
                .param("studentId", "9503")
                .param("days", "7"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].minutes").value(30));
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    @Transactional
    void teacherInnovationEvaluation() throws Exception {
        innovationMetricEventMapper.delete(new LambdaQueryWrapper<InnovationMetricEvent>()
            .eq(InnovationMetricEvent::getTeacherId, 2L));

        ensureUser(2L, "teacher_eval", "TEACHER");
        ensureUser(4L, "student_eval", "STUDENT");

        Course course = createCourse(2L, "创新评估课程");

        createEnrollment(4L, course.getId());

        innovationMetricService.recordCourseEvent(4L, course.getId(), "assistant", "chat");
        innovationMetricService.recordCourseEvent(4L, course.getId(), "podcast", "generate");
        innovationMetricService.recordTeacherEvent(2L, "teacher_copilot", "view");

        mockMvc.perform(get("/api/stats/teacher/innovation-evaluation"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.summary.totalEvents").value(greaterThanOrEqualTo(3)))
            .andExpect(jsonPath("$.data.summary.activeUsers").value(greaterThanOrEqualTo(1)))
            .andExpect(jsonPath("$.data.features").isArray())
            .andExpect(jsonPath("$.data.features[*].featureKey", hasItems("assistant", "podcast", "teacher_copilot")))
            .andExpect(jsonPath("$.data.courses").isArray())
            .andExpect(jsonPath("$.data.courses[*].courseTitle", hasItem("创新评估课程")));
    }

    @Test
    @WithMockUser(username = "2", authorities = "TEACHER")
    @Transactional
    void teacherRerankSummaryEndpointAggregatesMetrics() throws Exception {
        ensureUser(2L, "teacher_rerank", "TEACHER");
        aiRerankMetricMapper.delete(new LambdaQueryWrapper<AiRerankMetric>()
            .eq(AiRerankMetric::getTeacherId, 2L));

        aiRerankMetricService.recordMetric(2L, "teach:assignments:pending", "success", true, 5, 3);
        aiRerankMetricService.recordMetric(2L, "teach:assignments:pending", "success", false, 4, 2);
        aiRerankMetricService.recordMetric(2L, "teach:activity", "skip", false, 3, 0);
        aiRerankMetricService.recordMetric(2L, "teach:activity", "error", false, 2, 0);

        mockMvc.perform(get("/api/stats/teacher/ai-rerank").param("days", "7"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.total").value(4))
            .andExpect(jsonPath("$.data.success").value(2))
            .andExpect(jsonPath("$.data.skip").value(1))
            .andExpect(jsonPath("$.data.error").value(1))
            .andExpect(jsonPath("$.data.adoptionRate").value(closeTo(25.0, 0.1)))
            .andExpect(jsonPath("$.data.scenes[*].scene", hasItem("teach:assignments:pending")));
    }

    private void ensureUser(Long id, String username, String role) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setPasswordHash("noop");
        user.setRole(role);
        user.setNickname(username);
        user.setCreatedAt(LocalDateTime.now());
        if (userMapper.selectById(id) == null) {
            userMapper.insert(user);
        } else {
            userMapper.updateById(user);
        }
    }

    private Course createCourse(Long teacherId, String title) {
        Course course = new Course();
        course.setTeacherId(teacherId);
        course.setTitle(title);
        course.setDescription(title + " fixture");
        course.setStatus(1);
        course.setCreatedAt(LocalDateTime.now());
        courseMapper.insert(course);
        return course;
    }

    private Classroom createClassroom(Long teacherId, String name) {
        Classroom classroom = new Classroom();
        classroom.setName(name);
        classroom.setCode("SC" + teacherId + (System.nanoTime() % 1_000_000));
        classroom.setTeacherId(teacherId);
        classroom.setCreatedAt(LocalDateTime.now());
        classroomMapper.insert(classroom);
        return classroom;
    }

    private void createClassMember(Long classId, Long userId) {
        ClassMember member = new ClassMember();
        member.setClassId(classId);
        member.setUserId(userId);
        member.setRole("STUDENT");
        member.setJoinedAt(LocalDateTime.now());
        classMemberMapper.insert(member);
    }

    private void createEnrollment(Long userId, Long courseId) {
        Enroll enroll = new Enroll();
        enroll.setCourseId(courseId);
        enroll.setUserId(userId);
        enroll.setCreatedAt(LocalDateTime.now());
        enrollMapper.insert(enroll);
    }

    private Section createSection(Long courseId, String title, int sort) {
        Section section = new Section();
        section.setCourseId(courseId);
        section.setTitle(title);
        section.setSort(sort);
        section.setCreatedAt(LocalDateTime.now());
        sectionMapper.insert(section);
        return section;
    }

    private void createProgress(Long userId, Long courseId, Long sectionId, int progressValue) {
        Progress progress = new Progress();
        progress.setUserId(userId);
        progress.setCourseId(courseId);
        progress.setSectionId(sectionId);
        progress.setProgress(progressValue);
        progress.setLastLearnAt(LocalDateTime.now());
        progressMapper.insert(progress);
    }

    private void createStudySession(Long userId, Long courseId, int durationSeconds) {
        StudySession session = new StudySession();
        session.setUserId(userId);
        session.setCourseId(courseId);
        session.setSource("course");
        session.setStatus(StudySessionStatus.COMPLETED);
        session.setStartAt(LocalDateTime.now().minusHours(2));
        session.setEndAt(LocalDateTime.now().minusHours(1));
        session.setDurationSeconds(durationSeconds);
        studySessionMapper.insert(session);
    }
}
