package com.example.learning.modules.learn.service;

import com.example.learning.common.exception.BizException;
import com.example.learning.modules.achievement.service.AchievementService;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.entity.Resource;
import com.example.learning.modules.course.entity.Section;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.ResourceMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.entity.StudySession;
import com.example.learning.modules.learn.entity.StudySessionStatus;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.StudySessionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class StudySessionTrustTest {
    private final StudySessionMapper sessions = mock(StudySessionMapper.class);
    private final CourseMapper courses = mock(CourseMapper.class);
    private final SectionMapper sections = mock(SectionMapper.class);
    private final ResourceMapper resources = mock(ResourceMapper.class);
    private final EnrollMapper enrollments = mock(EnrollMapper.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final KnowledgeMasteryService mastery = mock(KnowledgeMasteryService.class);
    private final Clock clock = mock(Clock.class);
    private final Instant initial = Instant.parse("2026-09-26T08:00:00Z");
    private StudySessionService service;
    private StudySession active;
    private ObjectProvider<AchievementService> achievements;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setup() {
        achievements = mock(ObjectProvider.class);
        ObjectProvider<KnowledgeMasteryService> knowledge = mock(ObjectProvider.class);
        when(knowledge.getIfAvailable()).thenReturn(mastery);
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        time(0);
        service = new StudySessionService(sessions, publisher, achievements, knowledge,
            courses, sections, resources, enrollments, clock);
        when(sessions.lockStudyUser(1L)).thenReturn(1L);
        when(enrollments.selectCount(any())).thenReturn(1L);
        Course course = new Course(); course.setId(10L); course.setStatus(1);
        when(courses.selectById(10L)).thenReturn(course);
        Section section = new Section(); section.setId(20L); section.setCourseId(10L);
        when(sections.selectById(20L)).thenReturn(section);
        Resource resource = new Resource(); resource.setId(30L); resource.setCourseId(10L); resource.setSectionId(20L);
        when(resources.selectById(30L)).thenReturn(resource);
        active = new StudySession(); active.setId(100L); active.setUserId(1L);
        active.setCourseId(10L); active.setSectionId(20L); active.setResourceId(30L);
        active.setStatus(StudySessionStatus.ACTIVE); active.setDurationSeconds(0);
        active.setStartAt(local(0)); active.setEndAt(local(0));
        when(sessions.lockSession(100L, 1L)).thenReturn(active);
    }

    private LocalDateTime local(long seconds) { return LocalDateTime.ofInstant(initial.plusSeconds(seconds), ZoneOffset.UTC); }
    private void time(long seconds) { when(clock.instant()).thenReturn(initial.plusSeconds(seconds)); }
    private void rejects(int code, Runnable operation) {
        assertEquals(code, assertThrows(BizException.class, operation::run).getCode());
    }

    @Test void startDerivesContextAndIgnoresClientClock() {
        StudySession created = service.startSession(1L, null, null, 30L, "resource", local(-3600));
        assertEquals(10L, created.getCourseId()); assertEquals(20L, created.getSectionId());
        assertEquals(local(0), created.getStartAt()); assertEquals(local(0), created.getEndAt());
        assertEquals(0, created.getDurationSeconds());
        var order = inOrder(sessions);
        order.verify(sessions).lockStudyUser(1L);
        order.verify(sessions).selectList(any());
        order.verify(sessions).insert(created);
    }

    @Test void rejectsForeignAssociationsAndUnenrolledAccessBeforeWriting() {
        rejects(400, () -> service.startSession(1L, 99L, null, 30L, "resource", null));
        rejects(400, () -> service.startSession(1L, 10L, 99L, 30L, "resource", null));
        rejects(400, () -> service.startSession(1L, 99L, 20L, null, "section", null));
        rejects(400, () -> service.startSession(1L, null, null, null, "course", null));
        when(enrollments.selectCount(any())).thenReturn(0L);
        rejects(403, () -> service.startSession(1L, 10L, null, null, "course", null));
        verify(sessions, never()).insert(any(StudySession.class));
        verify(sessions, never()).updateById(any(StudySession.class));
    }

    @Test void rejectsMissingOrUnpublishedResourcesAndRevokedEnrollment() {
        rejects(404, () -> service.startSession(1L, null, null, 999L, "resource", null));
        courses.selectById(10L).setStatus(0);
        rejects(404, () -> service.startSession(1L, 10L, null, null, "course", null));
        courses.selectById(10L).setStatus(1);
        when(enrollments.selectCount(any())).thenReturn(0L);
        rejects(403, () -> service.heartbeat(1L, 100L, null));
        assertEquals(StudySessionStatus.CANCELLED,
            service.finishSession(1L, 100L, null, StudySessionStatus.CANCELLED).getStatus());
        verifyNoInteractions(mastery);
    }

    @Test void heartbeatUsesServerElapsedTimeAndClockRollbackCannotReduceDuration() {
        time(60);
        service.heartbeat(1L, 100L, local(7200));
        assertEquals(60, active.getDurationSeconds()); assertEquals(local(60), active.getEndAt());
        time(30); service.heartbeat(1L, 100L, local(-1000));
        assertEquals(60, active.getDurationSeconds()); assertEquals(local(60), active.getEndAt());
    }

    @Test void disconnectedGapDoesNotAccrueAndRepeatedFinishHasNoSideEffects() {
        time(60); service.heartbeat(1L, 100L, null);
        time(3600); service.heartbeat(1L, 100L, null);
        assertEquals(StudySessionStatus.TIMEOUT, active.getStatus());
        assertEquals(60, active.getDurationSeconds());
        service.finishSession(1L, 100L, local(7200), StudySessionStatus.COMPLETED);
        service.resumeSession(1L, 100L, null);
        verify(mastery, times(1)).recordStudySession(active);
        verify(publisher, times(1)).publishEvent(any(Object.class));
        verify(sessions, times(2)).updateById(active);
    }

    @Test void pauseResumePreservesStartAndExcludesPauseGap() {
        time(60); service.pauseSession(1L, 100L, local(3000));
        assertEquals(60, active.getDurationSeconds());
        time(3600); service.resumeSession(1L, 100L, local(-3600));
        assertEquals(local(0), active.getStartAt());
        time(3660); service.finishSession(1L, 100L, local(9000), StudySessionStatus.COMPLETED);
        assertEquals(120, active.getDurationSeconds());
        assertEquals(StudySessionStatus.COMPLETED, active.getStatus());
    }

    @Test void finishingPausedSessionDoesNotChargePauseTime() {
        time(60); service.pauseSession(1L, 100L, null);
        time(3600); service.finishSession(1L, 100L, null, StudySessionStatus.COMPLETED);
        assertEquals(60, active.getDurationSeconds()); assertEquals(local(60), active.getEndAt());
    }

    @Test void fourHourCapIsEnforcedOnAccumulatedTime() {
        active.setDurationSeconds(14390);
        time(60); service.heartbeat(1L, 100L, null);
        assertEquals(14400, active.getDurationSeconds());
        assertEquals(local(10), active.getEndAt());
        assertEquals(StudySessionStatus.TIMEOUT, active.getStatus());
    }

    @Test void newSessionClosesPausedSessionSoItCannotBeResumedAlongsideNewOne() {
        active.setStatus(StudySessionStatus.PAUSED); active.setDurationSeconds(60);
        when(sessions.selectList(any())).thenReturn(List.of(active));
        service.startSession(1L, 10L, null, null, "course", null);
        assertEquals(StudySessionStatus.TIMEOUT, active.getStatus());
        assertEquals(StudySessionStatus.TIMEOUT, service.resumeSession(1L, 100L, null).getStatus());
    }

    @Test void finishRejectsNonterminalStatusAndOtherAccounts() {
        rejects(400, () -> service.finishSession(1L, 100L, null, StudySessionStatus.ACTIVE));
        rejects(400, () -> service.finishSession(1L, 100L, null, StudySessionStatus.PAUSED));
        when(sessions.lockStudyUser(2L)).thenReturn(2L);
        rejects(404, () -> service.finishSession(2L, 100L, null, StudySessionStatus.COMPLETED));
        rejects(400, () -> service.heartbeat(null, 100L, null));
        verify(sessions, never()).updateById(any(StudySession.class));
    }

    @Test void timeoutRereadsStateAfterLockAndDoesNotFinishARecentlyUpdatedSession() {
        when(sessions.selectList(any())).thenReturn(List.of(active));
        active.setEndAt(local(100));
        time(200);
        assertEquals(0, service.timeoutSessions(local(60)));
        verify(sessions, never()).updateById(any(StudySession.class));
    }

    @Test void cleanupCompletesDisconnectedSessionOnceWithoutCountingTheGap() {
        active.setDurationSeconds(60);
        when(sessions.selectList(any())).thenReturn(List.of(active));
        time(3600);
        assertEquals(1, service.timeoutSessions(local(3480)));
        assertEquals(60, active.getDurationSeconds());
        assertEquals(StudySessionStatus.TIMEOUT, active.getStatus());
        assertEquals(0, service.timeoutSessions(local(3480)));
        verify(mastery, times(1)).recordStudySession(active);
    }

    @Test void cleanupJobUsesServerCutoffAndTransactionalService() {
        StudySessionService target = mock(StudySessionService.class);
        LocalDateTime before = LocalDateTime.now().minusSeconds(120);
        new StudySessionTimeoutJob(target).expireDisconnectedSessions();
        LocalDateTime after = LocalDateTime.now().minusSeconds(120);
        verify(target).timeoutSessions(argThat(cutoff -> !cutoff.isBefore(before) && !cutoff.isAfter(after)));
    }

    @Test void midnightHeartbeatSplitsOnlyCreditedSecondsAndDoesNotRepeatThem() {
        LocalDateTime before = LocalDateTime.of(2026, 9, 26, 23, 59, 30);
        active.setStartAt(before); active.setEndAt(before);
        when(clock.instant()).thenReturn(before.plusSeconds(60).toInstant(ZoneOffset.UTC));
        service.heartbeat(1L, 100L, null);
        service.heartbeat(1L, 100L, null);
        assertEquals(60, active.getDurationSeconds());
        verify(sessions).insertDailySeconds(100L, before.toLocalDate(), 30);
        verify(sessions).insertDailySeconds(100L, before.toLocalDate().plusDays(1), 30);
    }

    @Test void resumeOnLaterDayAttributesNewTimeWithoutChargingPausedDays() {
        time(60); service.pauseSession(1L, 100L, null);
        time(3 * 86400); service.resumeSession(1L, 100L, null);
        time(3 * 86400 + 60); service.finishSession(1L, 100L, null, StudySessionStatus.COMPLETED);
        assertEquals(120, active.getDurationSeconds());
        verify(sessions).insertDailySeconds(100L, local(0).toLocalDate(), 60);
        verify(sessions).insertDailySeconds(100L, local(3 * 86400).toLocalDate(), 60);
        verify(sessions, times(2)).insertDailySeconds(any(), any(), anyInt());
    }

    @Test void fractionalMidnightBoundaryPreservesTheCreditedTotal() {
        LocalDateTime before = LocalDateTime.of(2026, 9, 26, 23, 59, 59, 500_000_000);
        active.setStartAt(before); active.setEndAt(before);
        when(clock.instant()).thenReturn(before.plusSeconds(2).toInstant(ZoneOffset.UTC));
        service.heartbeat(1L, 100L, null);
        assertEquals(2, active.getDurationSeconds());
        assertEquals(before.plusSeconds(2), active.getEndAt());
        verify(sessions).insertDailySeconds(100L, before.toLocalDate(), 1);
        verify(sessions).insertDailySeconds(100L, before.toLocalDate().plusDays(1), 1);
    }

    @Test void timeoutAndClockRollbackNeverWriteUncreditedDailyTime() {
        time(-30); service.heartbeat(1L, 100L, null);
        time(121); service.heartbeat(1L, 100L, null);
        assertEquals(0, active.getDurationSeconds());
        verify(sessions, never()).insertDailySeconds(any(), any(), anyInt());
        verify(sessions, never()).incrementDailySeconds(any(), any(), anyInt());
    }

    @Test void dailyWriteFailureCannotSilentlyAdvanceSessionTotal() {
        time(60);
        when(sessions.incrementDailySeconds(any(), any(), anyInt())).thenThrow(new IllegalStateException("write failed"));
        assertThrows(IllegalStateException.class, () -> service.heartbeat(1L, 100L, null));
        assertEquals(0, active.getDurationSeconds());
        verify(sessions, never()).updateById(any(StudySession.class));
    }

    @Test void streakUsesCreditedDaysInsteadOfTheOriginalSessionStart() {
        AchievementService target = mock(AchievementService.class);
        when(achievements.getIfAvailable()).thenReturn(target);
        var today = new com.example.learning.modules.stats.model.DailyDuration();
        today.setStatDate(local(0).toLocalDate()); today.setTotalSeconds(30L);
        var yesterday = new com.example.learning.modules.stats.model.DailyDuration();
        yesterday.setStatDate(today.getStatDate().minusDays(1)); yesterday.setTotalSeconds(30L);
        var empty = new com.example.learning.modules.stats.model.DailyDuration();
        empty.setStatDate(today.getStatDate().minusDays(2)); empty.setTotalSeconds(0L);
        when(sessions.sumDailyDurationForUser(eq(1L), any())).thenReturn(List.of(today, yesterday, empty));
        active.setStartAt(local(-3 * 86400));
        time(60); service.finishSession(1L, 100L, null, StudySessionStatus.COMPLETED);
        verify(target).triggerStreakDays(1L, 2);
    }
}
