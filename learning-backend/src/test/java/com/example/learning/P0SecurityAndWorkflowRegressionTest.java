package com.example.learning;

import com.example.learning.common.exception.BizException;
import com.example.learning.common.exception.GlobalExceptionHandler;
import com.example.learning.config.ProtectedFileController;
import com.example.learning.modules.achievement.entity.Achievement;
import com.example.learning.modules.achievement.mapper.AchievementMapper;
import com.example.learning.modules.achievement.mapper.UserAchievementMapper;
import com.example.learning.modules.achievement.service.AchievementService;
import com.example.learning.modules.admin.entity.AdminSettings;
import com.example.learning.modules.admin.mapper.AdminSettingsMapper;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.classroom.entity.ClassMember;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.classroom.service.ClassroomService;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.course.service.CourseService;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.LearningPathMapper;
import com.example.learning.modules.learn.mapper.WrongQuestionMapper;
import com.example.learning.modules.learn.service.KnowledgeMasteryService;
import com.example.learning.modules.learn.service.WrongQuestionService;
import com.example.learning.modules.notification.NotificationService;
import com.example.learning.modules.peer.mapper.PeerReviewTaskMapper;
import com.example.learning.modules.quiz.mapper.QuizAttemptMapper;
import com.example.learning.modules.quiz.mapper.QuizMapper;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import com.example.learning.modules.user.service.UserService;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import com.example.learning.modules.work.service.AssignmentCrudSubService;
import com.example.learning.modules.work.service.AssignmentEventSubService;
import com.example.learning.modules.work.service.AssignmentGuardSubService;
import com.example.learning.modules.work.service.AssignmentSubmissionSubService;
import com.example.learning.audit.AuditService;
import com.example.learning.storage.FileStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.util.unit.DataSize;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class P0SecurityAndWorkflowRegressionTest {

    @TempDir
    Path tempStorageRoot;

    @Test
    void p001_updateResourceRejectsCrossTeacherHijackAndCrossNamespaceFileReference() {
        CourseMapper courseMapper = mock(CourseMapper.class);
        SectionMapper sectionMapper = mock(SectionMapper.class);
        ResourceMapper resourceMapper = mock(ResourceMapper.class);
        CourseService courseService = new CourseService(
            courseMapper, sectionMapper, resourceMapper, mock(UserService.class),
            mock(EnrollMapper.class), mock(AssignmentMapper.class), mock(SubmissionMapper.class),
            mock(QuizMapper.class), mock(QuizAttemptMapper.class), mock(PeerReviewTaskMapper.class),
            mock(LearningPathMapper.class)
        );

        Course teacherACourse = new Course();
        teacherACourse.setId(10L);
        teacherACourse.setTeacherId(100L);
        Course teacherBCourse = new Course();
        teacherBCourse.setId(20L);
        teacherBCourse.setTeacherId(200L);
        Resource teacherAResource = new Resource();
        teacherAResource.setId(1L);
        teacherAResource.setCourseId(10L);
        teacherAResource.setUrl("/files/resources/2026-12-02/a.pdf");

        when(resourceMapper.selectById(1L)).thenReturn(teacherAResource);
        when(courseMapper.selectById(10L)).thenReturn(teacherACourse);
        when(courseMapper.selectById(20L)).thenReturn(teacherBCourse);

        // 1. 教师 B 试图将教师 A 的资源改挂到自己名下课程 -> 被 loadManagedCourse 拦截（防枚举统一 404）
        Resource hijack = new Resource();
        hijack.setId(1L);
        hijack.setCourseId(20L);
        assertThatThrownBy(() -> courseService.updateResource(hijack, 200L, false))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isIn(403, 404));
        verify(resourceMapper, never()).updateById(any(Resource.class));

        // 2. 教师 B 创建课程时试图引用学生作业附件作为封面 -> 403
        Course evilCourse = new Course();
        evilCourse.setTitle("Evil");
        evilCourse.setCover("/files/submissions/2026-12-02/student.pdf");
        assertThatThrownBy(() -> courseService.createCourse(evilCourse, 200L, false))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));

        // 3. ProtectedFileController 对 submissions/ 命名空间绝不通过 Course.cover/Resource.url 放行
        FileStorageService realStorage = new FileStorageService(tempStorageRoot.toString(), "/files/", DataSize.ofMegabytes(5));
        SubmissionMapper submissionMapper = mock(SubmissionMapper.class);
        when(submissionMapper.selectList(any())).thenReturn(List.of());
        when(courseMapper.selectList(any())).thenReturn(List.of(teacherBCourse));
        ProtectedFileController fileController = new ProtectedFileController(
            realStorage, resourceMapper, courseMapper, mock(EnrollMapper.class),
            submissionMapper, mock(AssignmentMapper.class), mock(JdbcTemplate.class)
        );
        Authentication teacherBAuth = new UsernamePasswordAuthenticationToken(
            org.springframework.security.core.userdetails.User.withUsername("200").password("").authorities("TEACHER").build(),
            null
        );
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/files/submissions/2026-12-02/student.pdf");
        assertThatThrownBy(() -> fileController.download(req, teacherBAuth))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));
        verify(courseMapper, never()).selectList(any());
    }

    @Test
    void p002_classroomRejectsNonStudentAddMasksPiiAndIsolatesRemarkName() {
        ClassroomMapper classroomMapper = mock(ClassroomMapper.class);
        ClassMemberMapper memberMapper = mock(ClassMemberMapper.class);
        AssignmentMapper assignmentMapper = mock(AssignmentMapper.class);
        UserService userService = mock(UserService.class);
        ClassroomService classroomService = new ClassroomService(
            classroomMapper, memberMapper, assignmentMapper, userService
        );

        Classroom classroom = new Classroom();
        classroom.setId(5L);
        classroom.setTeacherId(100L);
        when(classroomMapper.selectById(5L)).thenReturn(classroom);
        when(classroomMapper.selectOne(any())).thenReturn(classroom);

        User adminUser = new User();
        adminUser.setId(1L);
        adminUser.setRole("ADMIN");
        adminUser.setEmail("admin@example.com");
        adminUser.setPhone("13812345678");
        when(userService.findById(1L)).thenReturn(Optional.of(adminUser));

        // 教师拉管理员入班 -> 403
        assertThatThrownBy(() -> classroomService.addMember(100L, false, 5L, 1L, "STUDENT"))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));

        // 教师拉学生入班 -> 成功，但邮箱/手机被脱敏
        User student = new User();
        student.setId(2L);
        student.setRole("STUDENT");
        student.setNickname("原始全局昵称");
        student.setEmail("student@example.com");
        student.setPhone("13987654321");
        when(userService.findById(2L)).thenReturn(Optional.of(student));
        when(memberMapper.selectOne(any())).thenReturn(null);

        ClassroomService.MemberProfile added = classroomService.addMember(100L, false, 5L, 2L, "STUDENT");
        assertThat(added.email()).isEqualTo("s***@example.com");
        assertThat(added.phone()).isEqualTo("139****4321");

        // 教师修改成员备注名 -> 仅更新 ClassMember.remarkName，严禁调用 userService.updateNickname
        ClassMember member = new ClassMember();
        member.setId(77L);
        member.setClassId(5L);
        member.setUserId(2L);
        member.setRole("STUDENT");
        when(memberMapper.selectById(77L)).thenReturn(member);

        ClassroomService.MemberProfile renamed = classroomService.updateMemberNickname(100L, false, 5L, 77L, "一班小明");
        assertThat(renamed.nickname()).isEqualTo("一班小明");
        assertThat(member.getRemarkName()).isEqualTo("一班小明");
        verify(userService, never()).updateNickname(any(), anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void p003_wrongQuestionRejectsUnenrolledCourseAccess() {
        WrongQuestionMapper wqMapper = mock(WrongQuestionMapper.class);
        CourseMapper courseMapper = mock(CourseMapper.class);
        EnrollMapper enrollMapper = mock(EnrollMapper.class);
        UserService userService = mock(UserService.class);
        ObjectProvider provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);

        WrongQuestionService service = new WrongQuestionService(
            wqMapper, mock(KnowledgeMasteryService.class), provider
        );
        ReflectionTestUtils.setField(service, "courseMapper", courseMapper);
        ReflectionTestUtils.setField(service, "enrollMapper", enrollMapper);
        ReflectionTestUtils.setField(service, "userService", userService);

        Course publishedCourse = new Course();
        publishedCourse.setId(88L);
        publishedCourse.setStatus(1);
        publishedCourse.setTeacherId(100L);
        User student = new User();
        student.setId(2L);
        student.setRole("STUDENT");

        when(courseMapper.selectById(88L)).thenReturn(publishedCourse);
        when(userService.findById(2L)).thenReturn(Optional.of(student));
        when(enrollMapper.selectCount(any())).thenReturn(0L);

        assertThatThrownBy(() -> service.addWrongQuestion(2L, 88L, null, "Q", "A", "B"))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));
    }

    @Test
    void p004_teacherRoleSelectionRequiresValidInviteCode() {
        UserMapper userMapper = mock(UserMapper.class);
        AdminSettingsMapper settingsMapper = mock(AdminSettingsMapper.class);
        AdminSettingsService settingsService = new AdminSettingsService(settingsMapper);
        UserService userService = new UserService(userMapper, settingsService, mock(AuditService.class));

        AdminSettings settings = new AdminSettings();
        settings.setId(1L);
        settings.setTeacherInviteCode("SECRET-TEACH");
        when(settingsMapper.selectCurrentById(1L)).thenReturn(settings);

        User pending = new User();
        pending.setId(9L);
        pending.setRole("PENDING");
        when(userMapper.selectById(9L)).thenReturn(pending);
        when(userMapper.selectForUpdate(9L)).thenReturn(pending);

        // 无邀请码或错误邀请码均 403
        assertThatThrownBy(() -> userService.selectRole(9L, "TEACHER", null))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));
        assertThatThrownBy(() -> userService.selectRole(9L, "TEACHER", "WRONG"))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));

        // 正确邀请码成功升级 TEACHER
        User upgraded = userService.selectRole(9L, "TEACHER", "SECRET-TEACH");
        assertThat(upgraded.getRole()).isEqualTo("TEACHER");
    }

    @Test
    @SuppressWarnings("unchecked")
    void p005_gradedSubmissionCannotBeOverwrittenByResubmission() {
        SubmissionMapper submissionMapper = mock(SubmissionMapper.class);
        AssignmentMapper assignmentMapper = mock(AssignmentMapper.class);
        ClassMemberMapper classMemberMapper = mock(ClassMemberMapper.class);
        EnrollMapper enrollMapper = mock(EnrollMapper.class);

        AssignmentSubmissionSubService service = new AssignmentSubmissionSubService(
            assignmentMapper,
            submissionMapper,
            classMemberMapper,
            enrollMapper,
            mock(AssignmentEventSubService.class),
            mock(ObjectProvider.class),
            mock(ObjectProvider.class),
            mock(com.example.learning.storage.DocumentFileCleanupService.class),
            mock(FileStorageService.class)
        );

        Assignment assignment = new Assignment();
        assignment.setId(30L);
        assignment.setCourseId(10L);
        assignment.setDeadline(LocalDateTime.now().plusDays(1));
        when(assignmentMapper.lockById(30L)).thenReturn(assignment);
        when(enrollMapper.selectCount(any())).thenReturn(1L);

        Submission graded = new Submission();
        graded.setId(50L);
        graded.setAssignmentId(30L);
        graded.setUserId(2L);
        graded.setScore(85);
        graded.setGradedAt(LocalDateTime.now().minusHours(1));
        when(submissionMapper.lockOwned(30L, 2L)).thenReturn(graded);

        assertThatThrownBy(() -> service.submit(30L, 2L, "new answer", null))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(409));
        verify(submissionMapper, never()).updateSubmission(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void p006_achievementServerFactsDoesNotUnlockWhenActualMetricBelowThreshold() {
        AchievementMapper achievementMapper = mock(AchievementMapper.class);
        UserAchievementMapper userAchievementMapper = mock(UserAchievementMapper.class);
        ObjectProvider provider = mock(ObjectProvider.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);

        AchievementService service = new AchievementService(achievementMapper, userAchievementMapper, provider);
        ReflectionTestUtils.setField(service, "jdbcTemplate", jdbcTemplate);

        Achievement a = new Achievement();
        a.setId(1L);
        a.setCategory("learning");
        a.setThreshold(600);
        when(achievementMapper.selectList(any())).thenReturn(List.of(a));
        when(userAchievementMapper.selectList(any())).thenReturn(List.of());
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class), eq(2L))).thenReturn(120L); // 仅 2 分钟

        List<Achievement> unlocked = service.checkAndUnlockFromServerFacts(2L, "learning");
        assertThat(unlocked).isEmpty();
        verify(userAchievementMapper, never()).insert(any());
    }

    @Test
    void p007_assignmentCreateRejectsAnotherTeachersClassId() {
        AssignmentGuardSubService guard = mock(AssignmentGuardSubService.class);
        ClassroomService classroomService = mock(ClassroomService.class);
        NotificationService notificationService = mock(NotificationService.class);
        AssignmentCrudSubService service = new AssignmentCrudSubService(
            mock(AssignmentMapper.class),
            mock(SubmissionMapper.class),
            guard,
            mock(AssignmentEventSubService.class),
            notificationService
        );
        ReflectionTestUtils.setField(service, "classroomService", classroomService);

        when(classroomService.resolveClassroomForOperator(100L, 999L, false))
            .thenThrow(new BizException(403, "无权管理该班级"));

        Assignment assignment = new Assignment();
        assignment.setCourseId(10L);
        assignment.setClassId(999L);
        assignment.setTitle("Injected");

        assertThatThrownBy(() -> service.create(100L, false, assignment))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));
        verify(notificationService, never()).pushToClass(any(), any());
    }

    @Test
    void p009_globalExceptionHandlerReturnsHttp401ForUnauthorizedBizException() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        var unauthorized = handler.handleBiz(new BizException(401, "未登录"));
        assertThat(unauthorized.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unauthorized.getBody()).isNotNull();
        assertThat(unauthorized.getBody().getCode()).isEqualTo(401);

        var biz400 = handler.handleBiz(new BizException(400, "参数错误"));
        assertThat(biz400.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(biz400.getBody().getCode()).isEqualTo(400);
    }
}
