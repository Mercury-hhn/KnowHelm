package com.example.learning.modules.stats.service;

import com.example.learning.ai.EvidenceChainService;
import com.example.learning.ai.EvidenceItem;
import com.example.learning.modules.admin.entity.AdminSettings;
import com.example.learning.modules.admin.mapper.AdminSettingsMapper;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.course.entity.Course;
import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.entity.Enroll;
import com.example.learning.modules.learn.mapper.EnrollMapper;
import com.example.learning.modules.learn.model.KnowledgeMasteryCourseView;
import com.example.learning.modules.learn.service.KnowledgeMasteryService;
import com.example.learning.modules.profile.entity.UserProfile;
import com.example.learning.modules.profile.mapper.UserProfileMapper;
import com.example.learning.modules.stats.model.TeacherReport;
import com.example.learning.modules.user.service.UserService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TeacherInterventionCopilotServiceTest {
    @Test
    void disabledAiPreservesRuleBasedInterventionsAndSkipsEvidenceUntilEnabled() {
        TeacherReportSubService reports = mock(TeacherReportSubService.class);
        CourseMapper courses = mock(CourseMapper.class);
        EnrollMapper enrollments = mock(EnrollMapper.class);
        UserProfileMapper profiles = mock(UserProfileMapper.class);
        UserService users = mock(UserService.class);
        KnowledgeMasteryService mastery = mock(KnowledgeMasteryService.class);
        EvidenceChainService evidence = mock(EvidenceChainService.class);
        AdminSettingsMapper settingsMapper = mock(AdminSettingsMapper.class);
        AdminSettings settings = new AdminSettings();
        settings.setEnableAi(false);
        when(settingsMapper.selectCurrentById(1L)).thenReturn(settings);

        when(reports.teacherReport(7L, null, null)).thenReturn(new TeacherReport(
            null, List.of(), List.of(), List.of(), null, null,
            List.of(new TeacherReport.RiskStudent(9L, "测试学员", null, "LOW_ACTIVITY"))));
        Course course = new Course();
        course.setId(10L);
        course.setTeacherId(7L);
        course.setTitle("测试课程");
        when(courses.selectList(any())).thenReturn(List.of(course));
        Enroll enroll = new Enroll();
        enroll.setCourseId(10L);
        enroll.setUserId(9L);
        when(enrollments.selectList(any())).thenReturn(List.of(enroll));
        UserProfile profile = new UserProfile();
        profile.setWeakTopics("递归");
        when(profiles.selectOne(any())).thenReturn(profile);
        when(users.findByIds(any())).thenReturn(List.of());
        when(mastery.getCourseMastery(9L, 10L))
            .thenReturn(new KnowledgeMasteryCourseView(10L, 0, 0, 0, List.of()));

        TeacherInterventionCopilotService service = new TeacherInterventionCopilotService(
            reports, courses, enrollments, profiles, users, mastery, evidence,
            new AdminSettingsService(settingsMapper));

        var disabled = service.build(7L, null, null, 4);
        assertThat(disabled.items()).hasSize(1);
        var disabledItem = disabled.items().get(0);
        assertThat(disabledItem.courseId()).isEqualTo(10L);
        assertThat(disabledItem.weakPoints()).containsExactly("递归");
        assertThat(disabledItem.riskReasons()).contains("最近没有学习活跃记录");
        assertThat(disabledItem.actions()).contains("先安排复习：递归");
        assertThat(disabledItem.messageTemplate()).contains("测试学员", "测试课程", "递归");
        assertThat(disabledItem.evidence()).isEmpty();
        verifyNoInteractions(evidence);

        settings.setEnableAi(true);
        EvidenceItem source = new EvidenceItem("rag_chunk", 11L, "递归讲义", "证据内容",
            "resource", 10L, null, 12L, null);
        when(evidence.collectCourseEvidence(eq(10L), isNull(), anyString())).thenReturn(List.of(source));
        var enabledItem = service.build(7L, null, null, 4).items().get(0);
        assertThat(enabledItem.evidence()).containsExactly(source);
        assertThat(enabledItem.riskReasons()).isEqualTo(disabledItem.riskReasons());
        assertThat(enabledItem.actions()).isEqualTo(disabledItem.actions());
        assertThat(enabledItem.messageTemplate()).isEqualTo(disabledItem.messageTemplate());
        verify(evidence).collectCourseEvidence(eq(10L), isNull(), anyString());
    }
}
