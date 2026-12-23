package com.example.learning.modules.stats.service;

import com.example.learning.modules.classroom.mapper.ClassActivityLogMapper;
import com.example.learning.modules.classroom.mapper.ClassMemberMapper;
import com.example.learning.modules.classroom.mapper.ClassroomMapper;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.mapper.StudySessionMapper;
import com.example.learning.modules.profile.mapper.UserProfileMapper;
import com.example.learning.modules.profile.model.TeacherAlertSettings;
import com.example.learning.modules.stats.model.DailyDuration;
import com.example.learning.modules.user.service.UserService;
import com.example.learning.modules.work.mapper.AssignmentAuditMapper;
import com.example.learning.modules.work.mapper.SubmissionMapper;
import com.example.learning.modules.work.service.AssignmentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TeacherReportDailyTest {
    private final StudySessionMapper sessions = mock(StudySessionMapper.class);
    private TeacherReportSubService service;
    private final LocalDate first = LocalDate.of(2026, 9, 26);

    @BeforeEach
    void setup() {
        var courses = mock(CourseMapper.class);
        var course = new Course(); course.setId(10L); course.setTeacherId(5L);
        when(courses.selectList(any())).thenReturn(List.of(course));
        var alerts = mock(TeacherAlertsSubService.class);
        when(alerts.resolveAlertSettings(5L)).thenReturn(new TeacherAlertSettings());
        service = new TeacherReportSubService(courses, mock(ClassroomMapper.class),
            mock(ClassMemberMapper.class), mock(ClassActivityLogMapper.class), mock(EnrollMapper.class),
            mock(SubmissionMapper.class), mock(AssignmentAuditMapper.class), mock(AssignmentService.class),
            sessions, mock(UserProfileMapper.class), mock(UserService.class), mock(TeacherAlertService.class), alerts);
    }

    @Test
    void trendUsesCreditedDatesAndFillsOnlyMissingDaysWithZero() {
        var before = new DailyDuration(); before.setStatDate(first); before.setTotalSeconds(30L);
        var after = new DailyDuration(); after.setStatDate(first.plusDays(2)); after.setTotalSeconds(90L);
        when(sessions.sumDailyDurationByCourses(Set.of(10L), first.atStartOfDay(), first.plusDays(3).atStartOfDay()))
            .thenReturn(List.of(before, after));
        var trend = service.teacherReportTrend(5L, first, first.plusDays(2));
        assertThat(trend.studySeconds()).containsExactly(30L, 0L, 90L);
        assertThat(trend.dates()).containsExactly("2026-09-26", "2026-09-27", "2026-09-28");
        verify(sessions).sumDailyDurationByCourses(Set.of(10L), first.atStartOfDay(), first.plusDays(3).atStartOfDay());
        verify(sessions, never()).selectList(any());
    }

    @Test
    void activeCourseSummaryUsesTheSameScopedCreditedDateRange() {
        when(sessions.findActiveCourseIds(Set.of(10L), first.atStartOfDay(), first.plusDays(3).atStartOfDay()))
            .thenReturn(List.of(10L));
        var report = service.teacherReport(5L, first, first.plusDays(2));
        assertThat(report.summary().activeCourses()).isEqualTo(1);
        assertThat(report.courses()).hasSize(1);
        assertThat(report.courses().get(0).active()).isTrue();
        verify(sessions).findActiveCourseIds(Set.of(10L), first.atStartOfDay(), first.plusDays(3).atStartOfDay());
        verify(sessions, never()).selectList(any());
    }
}
