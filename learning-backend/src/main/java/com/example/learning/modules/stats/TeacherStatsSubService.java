package com.example.learning.modules.stats;
import lombok.Data;

import com.example.learning.modules.analytics.model.AiRerankSummary;
import com.example.learning.modules.analytics.service.AiRerankMetricService;
import com.example.learning.modules.stats.model.TeacherAlerts;
import com.example.learning.modules.stats.model.TeacherDashboardStats;
import com.example.learning.modules.stats.model.TeacherReport;
import com.example.learning.modules.stats.model.TeacherReportTrend;
import com.example.learning.modules.stats.service.TeacherAlertsSubService;
import com.example.learning.modules.stats.service.TeacherDashboardSubService;
import com.example.learning.modules.stats.service.TeacherReportSubService;

import org.springframework.stereotype.Service;

import java.time.LocalDate;

/**
 * 教师统计子服务门面：保持原有公开接口不变，内部委托给仪表盘/报表/告警子服务处理，
 * 以降低单文件复杂度并提升可维护性。
 */
@Service
public class TeacherStatsSubService {

    private final TeacherDashboardSubService dashboardSubService;
    private final TeacherReportSubService reportSubService;
    private final TeacherAlertsSubService alertsSubService;
    private final AiRerankMetricService aiRerankMetricService;

    public TeacherStatsSubService(TeacherDashboardSubService dashboardSubService,
                                 TeacherReportSubService reportSubService,
                                 TeacherAlertsSubService alertsSubService,
                                 AiRerankMetricService aiRerankMetricService) {
        this.dashboardSubService = dashboardSubService;
        this.reportSubService = reportSubService;
        this.alertsSubService = alertsSubService;
        this.aiRerankMetricService = aiRerankMetricService;
    }

    /**
     * 构建教师端仪表盘指标。
     */
    public TeacherDashboardStats teacherDashboard(Long teacherId) {
        return dashboardSubService.teacherDashboard(teacherId);
    }

    /**
     * 教师运营报表：返回课程/班级活跃度、AI 指标与风险学员等综合视图。
     */
    public TeacherReport teacherReport(Long teacherId, LocalDate start, LocalDate end) {
        return reportSubService.teacherReport(teacherId, start, end);
    }

    /**
     * 教师运营报表趋势：按日返回课堂活动、作业提交/批改与学习时长趋势。
     */
    public TeacherReportTrend teacherReportTrend(Long teacherId, LocalDate start, LocalDate end) {
        return reportSubService.teacherReportTrend(teacherId, start, end);
    }

    /**
     * 教师画像告警列表及阈值配置。
     */
    public TeacherAlerts teacherAlerts(Long teacherId, int limit) {
        return alertsSubService.teacherAlerts(teacherId, limit);
    }

    /**
     * 教师 AI 重排效果摘要。
     */
    public AiRerankSummary teacherRerankSummary(Long teacherId, int days) {
        if (teacherId == null) {
            return AiRerankSummary.empty();
        }
        return aiRerankMetricService.summary(teacherId, days);
    }
}
