package com.example.learning;

import com.example.learning.ai.AiController;
import com.example.learning.ai.AiGradingSubService;
import com.example.learning.ai.AiModelInvoker;
import com.example.learning.ai.AiService;
import com.example.learning.ai.AssistantChatTurnOrchestrator;
import com.example.learning.ai.AssistantFeatureRegistry;
import com.example.learning.ai.AssistantMemoryService;
import com.example.learning.ai.AssistantSavedAssetService;
import com.example.learning.ai.AssistantSessionService;
import com.example.learning.common.exception.BizException;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.classroom.entity.Classroom;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.classroom.service.ClassroomService;
import com.example.learning.modules.cms.mapper.CommentLikeMapper;
import com.example.learning.modules.cms.mapper.CommentMapper;
import com.example.learning.modules.cms.mapper.CourseRatingMapper;
import com.example.learning.modules.cms.mapper.NoticeMapper;
import com.example.learning.modules.cms.service.CmsService;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.course.service.CourseService;
import com.example.learning.modules.learn.entity.WrongQuestion;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.LearningPathMapper;
import com.example.learning.modules.learn.mapper.ProgressMapper;
import com.example.learning.modules.learn.mapper.WrongQuestionMapper;
import com.example.learning.modules.learn.service.KnowledgeMasteryService;
import com.example.learning.modules.learn.service.LearnService;
import com.example.learning.modules.learn.service.WrongQuestionService;
import com.example.learning.modules.message.DirectMessageService;
import com.example.learning.modules.message.mapper.DirectMessageMapper;
import com.example.learning.modules.notification.NotificationService;
import com.example.learning.modules.peer.mapper.PeerReviewTaskMapper;
import com.example.learning.modules.quiz.QuizService;
import com.example.learning.modules.quiz.entity.Quiz;
import com.example.learning.modules.quiz.mapper.QuizAttemptMapper;
import com.example.learning.modules.quiz.mapper.QuizMapper;
import com.example.learning.modules.quiz.mapper.QuizQuestionMapper;
import com.example.learning.modules.stats.CourseStatsSubService;
import com.example.learning.modules.stats.LeaderboardController;
import com.example.learning.modules.stats.LeaderboardService;
import com.example.learning.modules.analytics.service.InnovationMetricService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import com.example.learning.modules.work.entity.Assignment;
import com.example.learning.modules.work.mapper.AssignmentMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import com.example.learning.modules.work.service.AssignmentEventSubService;
import com.example.learning.modules.work.service.AssignmentSubmissionSubService;
import com.example.learning.storage.DocumentFileCleanupService;
import com.example.learning.storage.FileStorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class P1WorkflowAndSecurityRegressionTest {

    private Authentication auth(String userId, String role) {
        var principal = org.springframework.security.core.userdetails.User
            .withUsername(userId).password("").authorities(role).build();
        return new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
    }

    @Test
    void p101_quizBlocksQuestionsBeforeStartWindowAndBeforeAttemptStart() {
        QuizMapper quizMapper = mock(QuizMapper.class);
        QuizQuestionMapper questionMapper = mock(QuizQuestionMapper.class);
        QuizAttemptMapper attemptMapper = mock(QuizAttemptMapper.class);
        CourseMapper courseMapper = mock(CourseMapper.class);
        EnrollMapper enrollMapper = mock(EnrollMapper.class);
        ClassMemberMapper classMemberMapper = mock(ClassMemberMapper.class);

        QuizService quizService = new QuizService(
            quizMapper, questionMapper, attemptMapper, courseMapper,
            enrollMapper, classMemberMapper, mock(KnowledgeMasteryService.class),
            new ObjectMapper(), mock(ClassroomMapper.class), mock(SectionMapper.class)
        );

        Course published = new Course();
        published.setId(10L);
        published.setStatus(1);
        when(courseMapper.selectById(10L)).thenReturn(published);
        when(enrollMapper.selectCount(any())).thenReturn(1L);

        // 1. 未到 startAt -> 403
        Quiz futureQuiz = new Quiz();
        futureQuiz.setId(1L);
        futureQuiz.setCourseId(10L);
        futureQuiz.setStatus("PUBLISHED");
        futureQuiz.setStartAt(LocalDateTime.now().plusHours(2));
        when(quizMapper.selectById(1L)).thenReturn(futureQuiz);

        assertThatThrownBy(() -> quizService.getQuizWithQuestions(1L, 2L, "STUDENT", false))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));

        // 2. 已开考但限时测验未 startAttempt -> 返回 attemptRequired=true 且 questions 为空
        Quiz timedQuiz = new Quiz();
        timedQuiz.setId(2L);
        timedQuiz.setCourseId(10L);
        timedQuiz.setStatus("PUBLISHED");
        timedQuiz.setDurationMinutes(30);
        timedQuiz.setStartAt(LocalDateTime.now().minusMinutes(5));
        when(quizMapper.selectById(2L)).thenReturn(timedQuiz);
        when(attemptMapper.selectOne(any())).thenReturn(null);

        Map<String, Object> preview = quizService.getQuizWithQuestions(2L, 2L, "STUDENT", false);
        assertThat(preview.get("attemptRequired")).isEqualTo(true);
        assertThat((List<?>) preview.get("questions")).isEmpty();
        verify(questionMapper, never()).selectList(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void p102_wrongQuestionMasteredUpdateIsIdempotent() {
        WrongQuestionMapper wqMapper = mock(WrongQuestionMapper.class);
        KnowledgeMasteryService masteryService = mock(KnowledgeMasteryService.class);
        ObjectProvider provider = mock(ObjectProvider.class);
        WrongQuestionService service = new WrongQuestionService(wqMapper, masteryService, provider);

        WrongQuestion wq = new WrongQuestion();
        wq.setId(5L);
        wq.setUserId(2L);
        wq.setMastered(true);
        wq.setReviewCount(1);
        when(wqMapper.selectById(5L)).thenReturn(wq);

        service.updateMastered(2L, 5L, true);
        verify(wqMapper, never()).updateById(any());
        verify(masteryService, never()).recordWrongQuestionMastery(any(), anyBoolean());
    }

    @Test
    void p103_aiQuizGenerateAndMimicRejectCrossTeacherCourseOrSection() {
        CourseMapper courseMapper = mock(CourseMapper.class);
        SectionMapper sectionMapper = mock(SectionMapper.class);
        AiController controller = new AiController(
            mock(AiService.class), mock(LearnService.class), mock(AiModelInvoker.class),
            courseMapper, mock(AssistantSessionService.class), mock(InnovationMetricService.class),
            mock(AssistantFeatureRegistry.class), mock(AssistantMemoryService.class),
            mock(AssistantChatTurnOrchestrator.class), mock(AssistantSavedAssetService.class)
        );
        ReflectionTestUtils.setField(controller, "sectionMapper", sectionMapper);

        Course teacherACourse = new Course();
        teacherACourse.setId(10L);
        teacherACourse.setTeacherId(100L);
        Section teacherASection = new Section();
        teacherASection.setId(33L);
        teacherASection.setCourseId(10L);
        when(courseMapper.selectById(10L)).thenReturn(teacherACourse);
        when(sectionMapper.selectById(33L)).thenReturn(teacherASection);

        Authentication teacherB = auth("200", "TEACHER");
        MockMultipartFile pdf = new MockMultipartFile("file", "exam.pdf", "application/pdf", "pdf".getBytes());

        assertThatThrownBy(() -> controller.mimicExam(pdf, 5, 10L, teacherB))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));
        assertThatThrownBy(() -> controller.generate(
            new AiController.QuizGenerateRequest(33L, List.of("SINGLE"), 3, "medium", true), teacherB))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));
    }

    @Test
    void p104_leaderboardAndCourseStatsEnforceMembershipAndPublishedStatus() {
        LeaderboardController leaderboardController = new LeaderboardController(mock(LeaderboardService.class));
        ClassroomMapper classroomMapper = mock(ClassroomMapper.class);
        ClassMemberMapper classMemberMapper = mock(ClassMemberMapper.class);
        ReflectionTestUtils.setField(leaderboardController, "classroomMapper", classroomMapper);
        ReflectionTestUtils.setField(leaderboardController, "classMemberMapper", classMemberMapper);

        Classroom classroom = new Classroom();
        classroom.setId(7L);
        classroom.setTeacherId(100L);
        when(classroomMapper.selectById(7L)).thenReturn(classroom);
        when(classMemberMapper.selectCount(any())).thenReturn(0L);

        assertThatThrownBy(() -> leaderboardController.classLeaderboard(7L, "weekly", "duration", auth("2", "STUDENT")))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));

        CourseMapper courseMapper = mock(CourseMapper.class);
        CourseStatsSubService statsService = new CourseStatsSubService(
            mock(EnrollMapper.class), mock(ProgressMapper.class), courseMapper, mock(SectionMapper.class)
        );
        Course draft = new Course();
        draft.setId(9L);
        draft.setStatus(0);
        draft.setTeacherId(100L);
        when(courseMapper.selectById(9L)).thenReturn(draft);

        assertThatThrownBy(() -> statsService.courseStats(9L, 2L, false))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));
    }

    @Test
    void p105_deleteClassroomBlockedWhenClassHasBoundAssignments() {
        ClassroomMapper classroomMapper = mock(ClassroomMapper.class);
        ClassMemberMapper memberMapper = mock(ClassMemberMapper.class);
        AssignmentMapper assignmentMapper = mock(AssignmentMapper.class);
        ClassroomService service = new ClassroomService(
            classroomMapper, memberMapper, assignmentMapper, mock(UserService.class)
        );

        Classroom classroom = new Classroom();
        classroom.setId(5L);
        classroom.setTeacherId(100L);
        when(classroomMapper.selectOne(any())).thenReturn(classroom);
        when(assignmentMapper.selectCount(any())).thenReturn(2L);

        assertThatThrownBy(() -> service.deleteClassroom(100L, false, 5L))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(409));
        verify(classroomMapper, never()).deleteById(any(Long.class));
    }

    @Test
    void p106_updateCourseIgnoresStatCountersAndRejectsInvalidStatus() {
        CourseMapper courseMapper = mock(CourseMapper.class);
        CourseService service = new CourseService(
            courseMapper, mock(SectionMapper.class), mock(ResourceMapper.class), mock(UserService.class),
            mock(EnrollMapper.class), mock(AssignmentMapper.class), mock(SubmissionMapper.class),
            mock(QuizMapper.class), mock(QuizAttemptMapper.class), mock(PeerReviewTaskMapper.class),
            mock(LearningPathMapper.class)
        );

        Course existing = new Course();
        existing.setId(10L);
        existing.setTeacherId(100L);
        existing.setViewCount(12);
        existing.setEnrollCount(5);
        existing.setStatus(1);
        when(courseMapper.selectForUpdate(10L)).thenReturn(existing);
        when(courseMapper.updateById(any(Course.class))).thenReturn(1);

        Course invalidStatus = new Course();
        invalidStatus.setId(10L);
        invalidStatus.setStatus(99);
        assertThatThrownBy(() -> service.updateCourse(invalidStatus, 100L, false))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(400));

        Course tamperStats = new Course();
        tamperStats.setId(10L);
        tamperStats.setTitle("Renamed");
        tamperStats.setViewCount(999999);
        tamperStats.setEnrollCount(88888);
        service.updateCourse(tamperStats, 100L, false);
        assertThat(existing.getViewCount()).isEqualTo(12);
        assertThat(existing.getEnrollCount()).isEqualTo(5);
        assertThat(existing.getTitle()).isEqualTo("Renamed");
    }

    @Test
    @SuppressWarnings("unchecked")
    void p107_unpublishedCourseRejectsAssignmentSubmitAndRating() {
        AssignmentMapper assignmentMapper = mock(AssignmentMapper.class);
        CourseMapper courseMapper = mock(CourseMapper.class);
        AssignmentSubmissionSubService subService = new AssignmentSubmissionSubService(
            assignmentMapper, mock(SubmissionMapper.class), mock(ClassMemberMapper.class),
            mock(EnrollMapper.class), mock(AssignmentEventSubService.class),
            mock(ObjectProvider.class), mock(ObjectProvider.class),
            mock(DocumentFileCleanupService.class), mock(FileStorageService.class)
        );
        ReflectionTestUtils.setField(subService, "courseMapper", courseMapper);

        Assignment a = new Assignment();
        a.setId(1L);
        a.setCourseId(10L);
        a.setDeadline(LocalDateTime.now().plusDays(1));
        when(assignmentMapper.lockById(1L)).thenReturn(a);
        Course unpublished = new Course();
        unpublished.setId(10L);
        unpublished.setStatus(0);
        when(courseMapper.selectById(10L)).thenReturn(unpublished);

        assertThatThrownBy(() -> subService.submit(1L, 2L, "content", null))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));

        CmsService cmsService = new CmsService(
            mock(CommentMapper.class), mock(CommentLikeMapper.class), mock(CourseRatingMapper.class),
            mock(NoticeMapper.class), courseMapper, mock(UserService.class), mock(NotificationService.class)
        );
        assertThatThrownBy(() -> cmsService.submitRating(10L, 2L, 5))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(403));
    }

    @Test
    void p108_aiGradingEnforcesGlobalAiDisableEvenInMockMode() {
        AiModelInvoker invoker = mock(AiModelInvoker.class);
        when(invoker.isMock()).thenReturn(true);
        doThrow(new BizException(503, "AI 功能已被管理员关闭")).when(invoker).ensureCapability(any());

        AiGradingSubService gradingSubService = new AiGradingSubService(invoker);
        assertThatThrownBy(() -> gradingSubService.grade("student answer", "rubric", 100))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(503));
    }

    @Test
    void p113_directMessageValidatesSelfSendLengthAndNonExistentReceiver() {
        UserService userService = mock(UserService.class);
        DirectMessageService service = new DirectMessageService(
            mock(DirectMessageMapper.class), mock(NotificationService.class), userService
        );
        assertThatThrownBy(() -> service.send(1L, 1L, "hi"))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(400));
        when(userService.findById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.send(1L, 999L, "hi"))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(404));
        User receiver = new User();
        receiver.setId(2L);
        when(userService.findById(2L)).thenReturn(Optional.of(receiver));
        assertThatThrownBy(() -> service.send(1L, 2L, "a".repeat(2001)))
            .isInstanceOfSatisfying(BizException.class, ex -> assertThat(ex.getCode()).isEqualTo(400));
    }
}
