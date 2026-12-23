package com.example.learning.modules.stats;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.classroom.entity.ClassActivityLog;
import com.example.learning.modules.classroom.mapper.ClassActivityLogMapper;
import com.example.learning.modules.profile.model.TeacherAlertSettings;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import com.example.learning.modules.stats.model.TeacherReport;
import com.example.learning.modules.stats.service.TeacherAlertService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Transactional
class TeacherAlertServiceTest extends AbstractIntegrationTest {

    @Autowired
    private TeacherAlertService teacherAlertService;

    @Autowired
    private ClassActivityLogMapper classActivityLogMapper;

    @Autowired
    private UserMapper userMapper;
    private Long teacherId;

    @BeforeEach
    void syntheticTeacher() {
        User teacher = new User();
        teacher.setUsername("teacher_alert_" + UUID.randomUUID());
        teacher.setRole("TEACHER");
        userMapper.insert(teacher);
        teacherId = teacher.getId();
    }

    @Test
    void publishAlertsCreatesLogsAndDeduplicates() {
        TeacherReport.TeacherReportSummary summary = new TeacherReport.TeacherReportSummary(
            3, 2, 4, 3, 62.5, 35.0, 120, 40, 45.0);
        TeacherAlertSettings settings = new TeacherAlertSettings();
        settings.setCompletionThreshold(80);
        settings.setRiskThreshold(30);

        teacherAlertService.publishAlerts(teacherId, summary, settings);

        List<ClassActivityLog> firstBatch = fetchAlerts(teacherId);
        assertThat(firstBatch)
            .extracting(ClassActivityLog::getActivityType)
            .containsExactlyInAnyOrder("ALERT_COMPLETION", "ALERT_RISK");

        teacherAlertService.publishAlerts(teacherId, summary, settings);
        List<ClassActivityLog> secondBatch = fetchAlerts(teacherId);
        assertThat(secondBatch).hasSize(firstBatch.size());
    }

    @Test
    void publishAlertsSkipsWhenUnderThreshold() {
        TeacherReport.TeacherReportSummary summary = new TeacherReport.TeacherReportSummary(
            2, 2, 2, 2, 90.0, 10.0, 40, 2, 5.0);
        TeacherAlertSettings settings = new TeacherAlertSettings();
        settings.setCompletionThreshold(80);
        settings.setRiskThreshold(30);

        teacherAlertService.publishAlerts(teacherId, summary, settings);

        assertThat(fetchAlerts(teacherId)).isEmpty();
    }

    private List<ClassActivityLog> fetchAlerts(Long teacherId) {
        return classActivityLogMapper.selectList(new LambdaQueryWrapper<ClassActivityLog>()
            .eq(ClassActivityLog::getUserId, teacherId)
            .likeRight(ClassActivityLog::getActivityType, "ALERT_")
            .ge(ClassActivityLog::getOccurredAt, LocalDateTime.now().minusHours(1)));
    }
}
