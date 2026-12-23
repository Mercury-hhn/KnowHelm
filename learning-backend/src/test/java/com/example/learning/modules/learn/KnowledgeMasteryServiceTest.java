package com.example.learning.modules.learn;

import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.entity.KnowledgeMastery;
import com.example.learning.modules.learn.entity.KnowledgeMasteryEvent;
import com.example.learning.modules.learn.entity.KnowledgePoint;
import com.example.learning.modules.learn.entity.StudySession;
import com.example.learning.modules.learn.mapper.KnowledgeMasteryEventMapper;
import com.example.learning.modules.learn.mapper.KnowledgeMasteryMapper;
import com.example.learning.modules.learn.mapper.KnowledgePointMapper;
import com.example.learning.modules.learn.model.KnowledgeMasteryCourseView;
import com.example.learning.modules.learn.service.KnowledgeMasteryService;
import com.example.learning.modules.quiz.entity.Quiz;
import com.example.learning.modules.quiz.entity.QuizQuestion;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class KnowledgeMasteryServiceTest {

    @ParameterizedTest
    @CsvSource({"5, 10, quiz_review_wrong", "6, 10, quiz_review_correct",
        "599999999, 1000000000, quiz_review_wrong", "600000000, 1000000000, quiz_review_correct"})
    void reviewedScoresUseTheSixtyPercentBoundaryWithoutOverflow(int awarded, int maximum, String eventType) throws Exception {
        var quiz = new Quiz();
        quiz.setId(10L);
        quiz.setCourseId(5L);
        quiz.setSectionId(501L);
        var question = new QuizQuestion();
        question.setId(2L);
        question.setType("SHORT");
        question.setContent("Explain trees");
        question.setScore(maximum);
        var point = new KnowledgePoint();
        point.setId(1L);
        point.setCourseId(5L);
        point.setSectionId(501L);
        point.setName("trees");
        when(knowledgePointMapper.findBySection(501L)).thenReturn(List.of(point));
        when(objectMapper.writeValueAsString(any())).thenReturn("{}");
        knowledgeMasteryService.recordQuizReview(3L, quiz, List.of(question), Map.of(2L, awarded));
        var event = ArgumentCaptor.forClass(KnowledgeMasteryEvent.class);
        verify(knowledgeMasteryEventMapper).insertJsonb(event.capture());
        assertThat(event.getValue().getSourceType()).isEqualTo(eventType);
    }

    @Mock
    private KnowledgeMasteryMapper knowledgeMasteryMapper;

    @Mock
    private KnowledgeMasteryEventMapper knowledgeMasteryEventMapper;

    @Mock
    private KnowledgePointMapper knowledgePointMapper;

    @Mock
    private SectionMapper sectionMapper;

    @Mock
    private ResourceMapper resourceMapper;

    @Mock
    private ObjectMapper objectMapper;

    @InjectMocks
    private KnowledgeMasteryService knowledgeMasteryService;

    @Test
    void recordStudySessionCreatesMasteryAndEventForSectionPoints() throws Exception {
        StudySession session = new StudySession();
        session.setId(101L);
        session.setUserId(3L);
        session.setCourseId(5L);
        session.setSectionId(501L);
        session.setDurationSeconds(1800);
        session.setStatus(com.example.learning.modules.learn.entity.StudySessionStatus.COMPLETED);
        session.setSource("section");

        KnowledgePoint point = new KnowledgePoint();
        point.setId(1L);
        point.setCourseId(5L);
        point.setSectionId(501L);
        point.setName("AI 定义与发展阶段");

        when(knowledgePointMapper.findBySection(501L)).thenReturn(List.of(point));
        // PERF-04 FIX: Now uses selectList for batch loading
        when(knowledgeMasteryMapper.selectList(any())).thenReturn(List.of());
        when(objectMapper.writeValueAsString(any())).thenReturn("{}");

        LocalDateTime before = LocalDateTime.now();
        knowledgeMasteryService.recordStudySession(session);
        LocalDateTime after = LocalDateTime.now();

        ArgumentCaptor<LocalDateTime> timestamp = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(knowledgeMasteryMapper).upsertAtomic(eq(3L), eq(5L), eq(501L), eq(1L),
            eq(6d), eq(1800L), eq(0), eq(0), eq(0), eq("study_session"), timestamp.capture());
        assertThat(timestamp.getValue()).isBetween(before, after);
        verify(knowledgeMasteryMapper, never()).insert(any(KnowledgeMastery.class));

        ArgumentCaptor<KnowledgeMasteryEvent> eventCaptor = ArgumentCaptor.forClass(KnowledgeMasteryEvent.class);
        verify(knowledgeMasteryEventMapper).insertJsonb(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getSourceType()).isEqualTo("study_session");
        assertThat(eventCaptor.getValue().getSourceId()).isEqualTo(101L);
        assertThat(eventCaptor.getValue().getUserId()).isEqualTo(3L);
        assertThat(eventCaptor.getValue().getCourseId()).isEqualTo(5L);
        assertThat(eventCaptor.getValue().getSectionId()).isEqualTo(501L);
        assertThat(eventCaptor.getValue().getKnowledgePointId()).isEqualTo(1L);
        assertThat(eventCaptor.getValue().getDeltaScore()).isEqualTo(6d);
        assertThat(eventCaptor.getValue().getEventTime()).isEqualTo(timestamp.getValue());
    }

    @Test
    void recordStudySessionAtomicallyIncrementsExistingMasteryAndRecordsEvent() throws Exception {
        StudySession session = new StudySession();
        session.setId(102L);
        session.setUserId(3L);
        session.setCourseId(5L);
        session.setSectionId(501L);
        session.setDurationSeconds(1800);
        session.setSource("section");
        KnowledgePoint point = new KnowledgePoint();
        point.setId(1L);
        point.setCourseId(5L);
        point.setSectionId(501L);
        KnowledgeMastery existing = new KnowledgeMastery();
        existing.setId(77L);
        existing.setKnowledgePointId(1L);
        when(knowledgePointMapper.findBySection(501L)).thenReturn(List.of(point));
        when(knowledgeMasteryMapper.selectList(any())).thenReturn(List.of(existing));
        when(objectMapper.writeValueAsString(any())).thenReturn("{}");

        LocalDateTime before = LocalDateTime.now();
        knowledgeMasteryService.recordStudySession(session);
        LocalDateTime after = LocalDateTime.now();

        ArgumentCaptor<LocalDateTime> eventTime = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> updatedAt = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(knowledgeMasteryMapper).incrementCountersAtomic(eq(77L), eq(6d), eq(1800L),
            eq(0), eq(0), eq(0), eq("study_session"), eventTime.capture(), updatedAt.capture());
        assertThat(eventTime.getValue()).isBetween(before, after);
        assertThat(updatedAt.getValue()).isEqualTo(eventTime.getValue());
        verify(knowledgeMasteryMapper, never()).insert(any(KnowledgeMastery.class));
        verify(knowledgeMasteryMapper, never()).upsertAtomic(any(), any(), any(), any(), anyDouble(),
            anyLong(), anyInt(), anyInt(), anyInt(), any(), any());
        ArgumentCaptor<KnowledgeMasteryEvent> event = ArgumentCaptor.forClass(KnowledgeMasteryEvent.class);
        verify(knowledgeMasteryEventMapper).insertJsonb(event.capture());
        assertThat(event.getValue().getSourceId()).isEqualTo(102L);
        assertThat(event.getValue().getSourceType()).isEqualTo("study_session");
        assertThat(event.getValue().getKnowledgePointId()).isEqualTo(1L);
        assertThat(event.getValue().getDeltaScore()).isEqualTo(6d);
        assertThat(event.getValue().getEventTime()).isEqualTo(eventTime.getValue());
    }

    @Test
    void recordStudySessionSkipsShortSessions() {
        StudySession session = new StudySession();
        session.setUserId(3L);
        session.setCourseId(5L);
        session.setSectionId(501L);
        session.setDurationSeconds(60);

        knowledgeMasteryService.recordStudySession(session);

        verifyNoInteractions(knowledgePointMapper, knowledgeMasteryMapper, knowledgeMasteryEventMapper);
    }

    @Test
    void getCourseMasteryBuildsSummaryFromPointsAndSnapshots() {
        KnowledgePoint point = new KnowledgePoint();
        point.setId(1L);
        point.setCourseId(5L);
        point.setSectionId(501L);
        point.setName("监督学习");
        point.setDescription("desc");
        point.setDifficulty(2);
        point.setEstimatedMinutes(20);

        KnowledgeMastery mastery = new KnowledgeMastery();
        mastery.setKnowledgePointId(1L);
        mastery.setMasteryScore(86.4);
        mastery.setStudySeconds(1200L);
        mastery.setCorrectCount(2);
        mastery.setWrongCount(1);
        mastery.setReviewCount(1);
        mastery.setUpdatedAt(LocalDateTime.now());

        Section section = new Section();
        section.setId(501L);
        section.setTitle("机器学习导论");

        when(knowledgePointMapper.findByCourse(5L)).thenReturn(List.of(point));
        when(knowledgeMasteryMapper.findByUserAndCourse(3L, 5L)).thenReturn(List.of(mastery));
        when(sectionMapper.selectBatchIds(anyCollection())).thenReturn(List.of(section));

        KnowledgeMasteryCourseView view = knowledgeMasteryService.getCourseMastery(3L, 5L);

        assertThat(view.courseId()).isEqualTo(5L);
        assertThat(view.totalPoints()).isEqualTo(1);
        assertThat(view.masteredPoints()).isEqualTo(1);
        assertThat(view.averageScore()).isEqualTo(86.4);
        assertThat(view.points()).hasSize(1);
        assertThat(view.points().get(0).sectionTitle()).isEqualTo("机器学习导论");
        assertThat(view.points().get(0).level()).isEqualTo("mastered");
    }
}
