package com.example.learning;

import com.example.learning.audit.AuditService;
import com.example.learning.auth.OtpService;
import com.example.learning.auth.controller.AuthController;
import com.example.learning.auth.dto.PasswordResetRequest;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.achievement.mapper.AchievementMapper;
import com.example.learning.modules.achievement.mapper.UserAchievementMapper;
import com.example.learning.modules.achievement.service.AchievementService;
import com.example.learning.modules.admin.AdminBulkImportController;
import com.example.learning.modules.admin.ExcelImportService;
import com.example.learning.modules.admin.service.AdminUserStatusService;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.classroom.service.ClassroomService;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.course.service.CourseService;
import com.example.learning.modules.export.ExportController;
import com.example.learning.modules.export.ReportExportService;
import com.example.learning.modules.learn.entity.VideoProgress;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.FavoriteMapper;
import com.example.learning.modules.learn.mapper.ProgressMapper;
import com.example.learning.modules.learn.mapper.VideoProgressMapper;
import com.example.learning.modules.learn.service.LearnService;
import com.example.learning.modules.notification.NotificationService;
import com.example.learning.modules.peer.PeerReviewService;
import com.example.learning.modules.peer.entity.PeerReviewResult;
import com.example.learning.modules.peer.entity.PeerReviewTask;
import com.example.learning.modules.peer.mapper.PeerReviewAssignmentMapper;
import com.example.learning.modules.peer.mapper.PeerReviewResultMapper;
import com.example.learning.modules.peer.mapper.PeerReviewTaskMapper;
import com.example.learning.modules.stats.StatsService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.entity.Submission;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import com.example.learning.modules.work.service.AssignmentCrudSubService;
import com.example.learning.modules.work.service.AssignmentEventSubService;
import com.example.learning.modules.work.service.AssignmentGuardSubService;
import com.example.learning.modules.work.service.AssignmentSubmissionSubService;
import com.example.learning.modules.work.service.PlagiarismService;
import com.example.learning.security.JwtUtil;
import com.example.learning.security.LoginRateLimiter;
import com.example.learning.security.TokenService;
import com.example.learning.security.TokenType;
import com.example.learning.storage.DocumentFileCleanupService;
import com.example.learning.storage.FileStorageService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class P2HardeningRegressionTest {

    @Test
    void passwordResetVerifiesOtpBeforeUserLookupAndRevokesSessions() {
        OtpService otpService = mock(OtpService.class);
        UserService userService = mock(UserService.class);
        TokenService tokenService = mock(TokenService.class);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        LoginRateLimiter rateLimiter = mock(LoginRateLimiter.class);
        AdminUserStatusService statusService = mock(AdminUserStatusService.class);
        AuditService auditService = mock(AuditService.class);

        AuthController controller = new AuthController(
            otpService, userService, tokenService, passwordEncoder, rateLimiter, statusService, auditService
        );
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");

        // Non-existent user should not leak 404; OTP verify runs first and returns uniform 400
        when(userService.findByEmail("ghost@example.com")).thenReturn(Optional.empty());
        PasswordResetRequest ghostReq = new PasswordResetRequest("email", "ghost@example.com", "123456", "NewPass123!");
        BizException ex = assertThrows(BizException.class, () -> controller.passwordReset(ghostReq, request));
        assertEquals(400, ex.getCode());
        verify(otpService).verify("email", "ghost@example.com", "123456", "127.0.0.1");
        verify(tokenService, never()).revokeUserSessions(anyLong());

        // Existing user gets password updated AND active sessions revoked
        User user = new User();
        user.setId(42L);
        user.setUsername("alice");
        user.setEmail("alice@example.com");
        when(userService.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.encode("NewPass123!")).thenReturn("encoded-hash");

        PasswordResetRequest validReq = new PasswordResetRequest("email", "alice@example.com", "654321", "NewPass123!");
        controller.passwordReset(validReq, request);

        verify(userService).updatePassword(42L, "encoded-hash");
        verify(tokenService).revokeUserSessions(42L);
    }

    @Test
    void tokenServiceRejectsTokensIssuedBeforeRevocation() {
        JwtUtil jwtUtil = new JwtUtil("0123456789abcdef0123456789abcdef0123456789abcdef", 60);
        UserService userService = mock(UserService.class);
        AdminUserStatusService statusService = mock(AdminUserStatusService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<StringRedisTemplate> redisProvider = mock(ObjectProvider.class);
        when(redisProvider.getIfAvailable()).thenReturn(null);

        TokenService tokenService = new TokenService(
            jwtUtil, userService, statusService, redisProvider, 60, 1440, true
        );
        User user = new User();
        user.setId(77L);
        user.setRole("STUDENT");

        TokenService.TokenPair pair = tokenService.generateTokenPair(user);
        assertNotNull(tokenService.parseAndValidate(pair.accessToken(), TokenType.ACCESS));

        tokenService.revokeUserSessions(77L);

        BizException accessEx = assertThrows(
            BizException.class,
            () -> tokenService.parseAndValidate(pair.accessToken(), TokenType.ACCESS)
        );
        assertEquals(401, accessEx.getCode());

        BizException refreshEx = assertThrows(
            BizException.class,
            () -> tokenService.parseAndValidate(pair.refreshToken(), TokenType.REFRESH)
        );
        assertEquals(401, refreshEx.getCode());
    }

    @Test
    void bulkImportClassMembersChecksClassroomOwnershipBeforeParsing() {
        ExcelImportService excelImportService = mock(ExcelImportService.class);
        UserService userService = mock(UserService.class);
        ClassroomService classroomService = mock(ClassroomService.class);
        CourseService courseService = mock(CourseService.class);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);

        AdminBulkImportController controller = new AdminBulkImportController(
            excelImportService, userService, classroomService, courseService, passwordEncoder
        );
        org.springframework.security.core.userdetails.UserDetails principal =
            org.springframework.security.core.userdetails.User.withUsername("200")
                .password("n/a")
                .authorities("TEACHER")
                .build();
        Authentication teacherAuth = new UsernamePasswordAuthenticationToken(
            principal, "n/a", principal.getAuthorities()
        );
        MultipartFile file = mock(MultipartFile.class);

        when(classroomService.resolveClassroomForOperator(200L, 99L, false))
            .thenThrow(new BizException(403, "无权操作该班级"));

        BizException ex = assertThrows(
            BizException.class,
            () -> controller.bulkImportClassMembers(99L, file, teacherAuth)
        );
        assertEquals(403, ex.getCode());
        verify(classroomService).resolveClassroomForOperator(200L, 99L, false);
        verify(excelImportService, never()).parseSheet(any());
        verify(userService, never()).findByAccount(anyString());
    }

    @Test
    void exportControllerCsvEscapeDefendsAgainstFormulaInjection() throws Exception {
        ExportController controller = new ExportController(
            mock(ReportExportService.class),
            mock(StatsService.class)
        );
        Method csvEscape = ExportController.class.getDeclaredMethod("csvEscape", String.class);
        csvEscape.setAccessible(true);

        assertEquals("'=CMD|'/C calc'!A0", csvEscape.invoke(controller, "=CMD|'/C calc'!A0"));
        assertEquals("'+1+1", csvEscape.invoke(controller, "+1+1"));
        assertEquals("'-2+3", csvEscape.invoke(controller, "-2+3"));
        assertEquals("'@SUM(A1:A2)", csvEscape.invoke(controller, "@SUM(A1:A2)"));
        assertEquals("Normal Text", csvEscape.invoke(controller, "Normal Text"));
        assertEquals("\"'=A1,B1\"", csvEscape.invoke(controller, "=A1,B1"));
    }

    @Test
    void assignmentSubmissionBlockedOncePeerReviewTaskExists() {
        AssignmentMapper assignmentMapper = mock(AssignmentMapper.class);
        SubmissionMapper submissionMapper = mock(SubmissionMapper.class);
        ClassMemberMapper classMemberMapper = mock(ClassMemberMapper.class);
        EnrollMapper enrollMapper = mock(EnrollMapper.class);
        AssignmentEventSubService eventSubService = mock(AssignmentEventSubService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<AchievementService> achievementProvider = mock(ObjectProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<PlagiarismService> plagiarismProvider = mock(ObjectProvider.class);
        DocumentFileCleanupService cleanup = mock(DocumentFileCleanupService.class);
        FileStorageService storage = mock(FileStorageService.class);
        PeerReviewTaskMapper peerReviewTaskMapper = mock(PeerReviewTaskMapper.class);

        AssignmentSubmissionSubService service = new AssignmentSubmissionSubService(
            assignmentMapper, submissionMapper, classMemberMapper, enrollMapper,
            eventSubService, achievementProvider, plagiarismProvider, cleanup, storage
        );
        ReflectionTestUtils.setField(service, "peerReviewTaskMapper", peerReviewTaskMapper);

        Assignment assignment = new Assignment();
        assignment.setId(55L);
        assignment.setCourseId(10L);
        assignment.setDeadline(LocalDateTime.now().plusDays(1));
        when(assignmentMapper.lockById(55L)).thenReturn(assignment);
        when(enrollMapper.selectCount(any())).thenReturn(1L);
        when(peerReviewTaskMapper.selectCount(any())).thenReturn(1L);

        BizException ex = assertThrows(
            BizException.class,
            () -> service.submit(55L, 300L, "late submission", null)
        );
        assertEquals(409, ex.getCode());
        verify(submissionMapper, never()).insert(any());
        verify(submissionMapper, never()).updateById(any());
    }

    @Test
    void peerReviewApplyScoresRequiresClosedAndSkipsAlreadyGraded() {
        PeerReviewTaskMapper taskMapper = mock(PeerReviewTaskMapper.class);
        PeerReviewAssignmentMapper praMapper = mock(PeerReviewAssignmentMapper.class);
        PeerReviewResultMapper resultMapper = mock(PeerReviewResultMapper.class);
        SubmissionMapper submissionMapper = mock(SubmissionMapper.class);
        AssignmentMapper assignmentMapper = mock(AssignmentMapper.class);
        AssignmentGuardSubService guardSubService = mock(AssignmentGuardSubService.class);

        PeerReviewService service = new PeerReviewService(
            taskMapper, praMapper, resultMapper, submissionMapper, assignmentMapper, guardSubService
        );

        // OPEN task rejected with 409
        PeerReviewTask openTask = new PeerReviewTask();
        openTask.setId(1L);
        openTask.setAssignmentId(55L);
        openTask.setStatus("OPEN");
        when(taskMapper.selectOne(any())).thenReturn(openTask);
        BizException openEx = assertThrows(
            BizException.class,
            () -> service.applyScoresToSubmissions(200L, false, 55L)
        );
        assertEquals(409, openEx.getCode());

        // CLOSED task applies rounded average to ungraded and skips graded
        PeerReviewTask closedTask = new PeerReviewTask();
        closedTask.setId(1L);
        closedTask.setAssignmentId(55L);
        closedTask.setStatus("CLOSED");
        when(taskMapper.selectOne(any())).thenReturn(closedTask);

        PeerReviewResult r1 = new PeerReviewResult();
        r1.setSubmissionId(101L);
        r1.setScore(80);
        PeerReviewResult r2 = new PeerReviewResult();
        r2.setSubmissionId(101L);
        r2.setScore(85);
        PeerReviewResult r3 = new PeerReviewResult();
        r3.setSubmissionId(102L);
        r3.setScore(70);
        when(resultMapper.selectList(any())).thenReturn(List.of(r1, r2, r3));

        Submission ungraded = new Submission();
        ungraded.setId(101L);
        ungraded.setAssignmentId(55L);
        ungraded.setScore(null);

        Submission alreadyGraded = new Submission();
        alreadyGraded.setId(102L);
        alreadyGraded.setAssignmentId(55L);
        alreadyGraded.setScore(95);

        when(submissionMapper.selectById(101L)).thenReturn(ungraded);
        when(submissionMapper.selectById(102L)).thenReturn(alreadyGraded);

        Map<String, Object> summary = service.applyScoresToSubmissions(200L, false, 55L);
        assertEquals(1, summary.get("appliedCount"));
        assertEquals(1, summary.get("skippedCount"));
        assertEquals(83, ungraded.getScore());
        assertNotNull(ungraded.getGradedAt());
        assertEquals(95, alreadyGraded.getScore());
        verify(submissionMapper, times(1)).updateById(ungraded);
        verify(submissionMapper, never()).updateById(alreadyGraded);
    }

    @Test
    void deleteAchievementAndAssignmentCleanUpDependentRecords() {
        AchievementMapper achievementMapper = mock(AchievementMapper.class);
        UserAchievementMapper userAchievementMapper = mock(UserAchievementMapper.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<NotificationService> notifProvider = mock(ObjectProvider.class);
        AchievementService achievementService = new AchievementService(
            achievementMapper, userAchievementMapper, notifProvider
        );

        achievementService.deleteAchievement(10L);
        verify(userAchievementMapper).delete(any());
        verify(achievementMapper).deleteById(10L);

        AssignmentMapper assignmentMapper = mock(AssignmentMapper.class);
        SubmissionMapper submissionMapper = mock(SubmissionMapper.class);
        AssignmentGuardSubService guardSubService = mock(AssignmentGuardSubService.class);
        AssignmentEventSubService eventSubService = mock(AssignmentEventSubService.class);
        NotificationService notificationService = mock(NotificationService.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);

        AssignmentCrudSubService crudService = new AssignmentCrudSubService(
            assignmentMapper, submissionMapper, guardSubService, eventSubService, notificationService
        );
        ReflectionTestUtils.setField(crudService, "jdbcTemplate", jdbcTemplate);

        Assignment existing = new Assignment();
        existing.setId(88L);
        existing.setCourseId(12L);
        when(guardSubService.assertAssignmentOwnedBy(200L, 88L, false)).thenReturn(existing);

        crudService.delete(200L, false, 88L);
        verify(jdbcTemplate, times(3)).update(anyString(), eq(88L));
        verify(submissionMapper).delete(any());
        verify(assignmentMapper).deleteById(88L);
    }

    @Test
    void videoProgressRejectsInvalidBoundsAndForgedCompletion() {
        EnrollMapper enrollMapper = mock(EnrollMapper.class);
        ProgressMapper progressMapper = mock(ProgressMapper.class);
        FavoriteMapper favoriteMapper = mock(FavoriteMapper.class);
        CourseMapper courseMapper = mock(CourseMapper.class);
        SectionMapper sectionMapper = mock(SectionMapper.class);
        ResourceMapper resourceMapper = mock(ResourceMapper.class);
        VideoProgressMapper videoProgressMapper = mock(VideoProgressMapper.class);

        LearnService learnService = new LearnService(
            enrollMapper, progressMapper, favoriteMapper, courseMapper,
            sectionMapper, resourceMapper, videoProgressMapper
        );

        // Negative timestamp rejected
        BizException negEx = assertThrows(
            BizException.class,
            () -> learnService.updateVideoProgress(1L, 10L, 100L, -5.0, 300.0, false)
        );
        assertEquals(400, negEx.getCode());

        // Exceeds duration + 2s rejected
        BizException overEx = assertThrows(
            BizException.class,
            () -> learnService.updateVideoProgress(1L, 10L, 100L, 350.0, 300.0, true)
        );
        assertEquals(400, overEx.getCode());

        Resource resource = new Resource();
        resource.setId(10L);
        resource.setCourseId(100L);
        Course course = new Course();
        course.setId(100L);
        course.setStatus(1);
        when(resourceMapper.selectById(10L)).thenReturn(resource);
        when(courseMapper.selectById(100L)).thenReturn(course);
        when(enrollMapper.selectCount(any())).thenReturn(1L);
        when(videoProgressMapper.findByUserAndResource(1L, 10L)).thenReturn(null);

        // Forged completed=true at currentTime=0 must be persisted as completed=false
        learnService.updateVideoProgress(1L, 10L, 100L, 0.0, 300.0, true);
        ArgumentCaptor<VideoProgress> insertCaptor = ArgumentCaptor.forClass(VideoProgress.class);
        verify(videoProgressMapper).insert(insertCaptor.capture());
        assertFalse(Boolean.TRUE.equals(insertCaptor.getValue().getCompleted()));

        // Genuine >= 90% progress with completed=true persists completed=true
        VideoProgress existing = insertCaptor.getValue();
        when(videoProgressMapper.findByUserAndResource(1L, 10L)).thenReturn(existing);
        learnService.updateVideoProgress(1L, 10L, 100L, 280.0, 300.0, true);
        verify(videoProgressMapper).updateById(existing);
        assertTrue(Boolean.TRUE.equals(existing.getCompleted()));
    }
}
