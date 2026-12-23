package com.example.learning.modules.stats;
import lombok.Data;

import com.example.learning.modules.analytics.model.AiRerankSummary;
import com.example.learning.modules.analytics.model.TeacherInnovationEvaluationView;
import com.example.learning.modules.analytics.service.InnovationMetricService;
import com.example.learning.modules.stats.model.CourseOverviewView;
import com.example.learning.modules.stats.model.CourseStatsView;
import com.example.learning.modules.stats.model.MyStatsView;
import com.example.learning.modules.stats.model.StudentDashboardStats;
import com.example.learning.modules.stats.model.TeacherAlerts;
import com.example.learning.modules.stats.model.TeacherDashboardStats;
import com.example.learning.modules.stats.model.TeacherInterventionCopilotView;
import com.example.learning.modules.stats.model.TeacherReport;
import com.example.learning.modules.stats.model.TeacherReportTrend;
import com.example.learning.modules.stats.model.TeacherSectionStatView;
import com.example.learning.modules.stats.model.WeeklyTrendsView;
import com.example.learning.modules.stats.service.TeacherInterventionCopilotService;

import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

/**
 * 统计服务门面：保持原有公开接口不变，内部委托给学生/课程/教师子服务处理，
 * 以降低单文件复杂度并提升可维护性。
 */
@Service
public class StatsService {

    private final StudentStatsSubService studentStatsSubService;
    private final CourseStatsSubService courseStatsSubService;
    private final TeacherStatsSubService teacherStatsSubService;
    private final TeacherInterventionCopilotService teacherInterventionCopilotService;
    private final InnovationMetricService innovationMetricService;

    public StatsService(StudentStatsSubService studentStatsSubService,
                        CourseStatsSubService courseStatsSubService,
                        TeacherStatsSubService teacherStatsSubService,
                        TeacherInterventionCopilotService teacherInterventionCopilotService,
                        InnovationMetricService innovationMetricService) {
        this.studentStatsSubService = studentStatsSubService;
        this.courseStatsSubService = courseStatsSubService;
        this.teacherStatsSubService = teacherStatsSubService;
        this.teacherInterventionCopilotService = teacherInterventionCopilotService;
        this.innovationMetricService = innovationMetricService;
    }

    /**
     * 查询指定用户的学习概要。
     */
    public MyStatsView myStats(Long userId) {
        return studentStatsSubService.myStats(userId);
    }

    /**
     * 查询单门课程的报名与完成情况。
     */
    public CourseStatsView courseStats(Long courseId) {
        return courseStatsSubService.courseStats(courseId);
    }

    public CourseStatsView courseStats(Long courseId, Long operatorId, boolean isAdmin) {
        return courseStatsSubService.courseStats(courseId, operatorId, isAdmin);
    }

    /**
     * 查询所有课程的报名及完成情况列表。
     */
    public List<CourseOverviewView> coursesOverview() {
        return courseStatsSubService.coursesOverview();
    }

    public List<CourseOverviewView> coursesOverview(Long operatorId, boolean isTeacher, boolean isAdmin) {
        return courseStatsSubService.coursesOverview(operatorId, isTeacher, isAdmin);
    }

    /**
     * 构建学生端仪表盘所需指标。
     */
    public StudentDashboardStats studentDashboard(Long userId) {
        return studentStatsSubService.studentDashboard(userId);
    }

    /**
     * 构建教师端仪表盘指标。
     */
    public TeacherDashboardStats teacherDashboard(Long teacherId) {
        return teacherStatsSubService.teacherDashboard(teacherId);
    }

    /**
     * 统计近 7 天的报名、作业提交与批改趋势，并返回个人与同班平均学习进度。
     */
    public WeeklyTrendsView weeklyTrends(Long userId) {
        return studentStatsSubService.weeklyTrends(userId);
    }

    /**
     * 教师运营报表：返回课程/班级活跃度、AI 指标与风险学员等综合视图。
     */
    public TeacherReport teacherReport(Long teacherId, LocalDate start, LocalDate end) {
        return teacherStatsSubService.teacherReport(teacherId, start, end);
    }

    /**
     * 教师运营报表趋势：按日返回课堂活动、作业提交/批改与学习时长趋势。
     */
    public TeacherReportTrend teacherReportTrend(Long teacherId, LocalDate start, LocalDate end) {
        return teacherStatsSubService.teacherReportTrend(teacherId, start, end);
    }

    /**
     * 教师画像告警列表及阈值配置。
     */
    public TeacherAlerts teacherAlerts(Long teacherId, int limit) {
        return teacherStatsSubService.teacherAlerts(teacherId, limit);
    }

    /**
     * 教师 AI 重排效果摘要。
     */
    public AiRerankSummary teacherRerankSummary(Long teacherId, int days) {
        return teacherStatsSubService.teacherRerankSummary(teacherId, days);
    }

    /**
     * 教师端章节完成率统计：返回各章节的完成率与难度评估。
     */
    public List<TeacherSectionStatView> teacherSectionStats(Long teacherId, Long classId, String period) {
        return courseStatsSubService.teacherSectionStats(teacherId, classId, period);
    }

    public TeacherInterventionCopilotView teacherCopilot(Long teacherId, LocalDate start, LocalDate end, int limit) {
        return teacherInterventionCopilotService.build(teacherId, start, end, limit);
    }

    public TeacherInnovationEvaluationView teacherInnovationEvaluation(Long teacherId, LocalDate start, LocalDate end) {
        return innovationMetricService.evaluation(teacherId, start, end);
    }
}
