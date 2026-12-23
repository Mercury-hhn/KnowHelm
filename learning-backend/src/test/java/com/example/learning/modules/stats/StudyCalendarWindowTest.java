package com.example.learning.modules.stats;

import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.course.mapper.SectionMapper;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.ProgressMapper;
import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.example.learning.modules.stats.controller.StatsController;
import com.example.learning.modules.stats.model.UserMetricValue;
import com.example.learning.modules.user.mapper.UserMapper;
import com.example.learning.modules.user.service.UserService;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class StudyCalendarWindowTest {
    @Test
    void currentAndComparisonLeaderboardPeriodsAreAdjacentCalendarWindows() {
        for (String period : List.of("weekly", "monthly")) {
            var sessions = mock(StudySessionMapper.class);
            var value = new UserMetricValue(); value.setUserId(1L); value.setValue(1.0);
            when(sessions.sumDurationMinutesByUser(any(), any())).thenReturn(List.of(value));
            var service = leaderboard(sessions);
            var earliestEnd = LocalDate.now().plusDays(1).atStartOfDay();
            service.getGlobalLeaderboard(period, "duration", 1L);
            var starts = ArgumentCaptor.forClass(LocalDateTime.class);
            var ends = ArgumentCaptor.forClass(LocalDateTime.class);
            verify(sessions, times(2)).sumDurationMinutesByUser(starts.capture(), ends.capture());
            var currentStart = starts.getAllValues().get(0);
            var currentEnd = ends.getAllValues().get(0);
            assertThat(currentEnd).isBetween(earliestEnd, LocalDate.now().plusDays(1).atStartOfDay());
            assertThat(currentStart.toLocalTime()).isEqualTo(LocalTime.MIDNIGHT);
            assertThat(currentStart).isEqualTo(period.equals("weekly")
                ? currentEnd.minusWeeks(1) : currentEnd.minusMonths(1));
            assertThat(ends.getAllValues().get(1)).isEqualTo(currentStart);
            assertThat(starts.getAllValues().get(1)).isEqualTo(period.equals("weekly")
                ? currentEnd.minusWeeks(2) : currentEnd.minusMonths(2));
        }
    }

    @Test
    void radarConsistencyIncludesTodayInThirtyCalendarDays() {
        var sessions = mock(StudySessionMapper.class);
        leaderboard(sessions).getKnowledgeRadar(1L, null);
        var start = ArgumentCaptor.forClass(LocalDateTime.class);
        var end = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(sessions).countActiveDaysForUserBetween(eq(1L), start.capture(), end.capture());
        assertThat(end.getValue().toLocalTime()).isEqualTo(LocalTime.MIDNIGHT);
        assertThat(start.getValue()).isEqualTo(end.getValue().minusDays(30));
        verify(sessions).averageActiveDaysForUsersBetween(null, start.getValue(), end.getValue());
    }

    @Test
    void teacherTimelineUsesInclusiveCalendarDaysAndRetainsAuthorizationCheck() {
        for (int days : List.of(0, 30, 500)) {
            var sessions = mock(StudySessionMapper.class);
            var authorization = mock(StatsAuthorizationService.class);
            var controller = new StatsController(mock(StatsService.class), mock(TeacherActivityService.class),
                authorization, mock(ClassMemberMapper.class), mock(CourseMapper.class),
                mock(SectionMapper.class), mock(ProgressMapper.class), sessions, mock(UserService.class));
            var admin = new UsernamePasswordAuthenticationToken("7", null,
                List.of(new SimpleGrantedAuthority("ADMIN")));
            var before = LocalDate.now().minusDays(Math.max(1, Math.min(days, 365)) - 1L).atStartOfDay();
            controller.studentTimeline(1L, days, admin);
            var start = ArgumentCaptor.forClass(LocalDateTime.class);
            verify(sessions).sumDailyDurationForUser(eq(1L), start.capture());
            assertThat(start.getValue()).isBetween(before,
                LocalDate.now().minusDays(Math.max(1, Math.min(days, 365)) - 1L).atStartOfDay());
            verify(authorization).assertCanReadStudent(admin, 1L);
        }
    }

    private static LeaderboardService leaderboard(StudySessionMapper sessions) {
        return new LeaderboardService(sessions, mock(ProgressMapper.class), mock(SubmissionMapper.class),
            mock(EnrollMapper.class), mock(UserMapper.class), mock(ClassMemberMapper.class));
    }
}
