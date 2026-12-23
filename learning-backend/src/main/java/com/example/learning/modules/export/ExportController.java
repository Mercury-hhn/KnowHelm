package com.example.learning.modules.export;

import com.example.learning.modules.export.ReportExportService.*;
import com.example.learning.modules.stats.StatsService;
import com.example.learning.modules.stats.model.MyStatsView;
import com.example.learning.modules.stats.model.StudentDashboardStats;
import com.example.learning.modules.stats.model.TeacherDashboardStats;
import com.example.learning.modules.stats.model.TeacherReport;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;

/**
 * 报表导出控制器。
 */
@RestController
@RequestMapping("/api/export")
@RequiredArgsConstructor
public class ExportController {

    private final ReportExportService reportExportService;
    private final StatsService statsService;

    /**
     * 导出学生个人学习报告。
     */
    @GetMapping("/student/report")
    public ResponseEntity<byte[]> exportStudentReport(
            Authentication authentication,
            @RequestParam(defaultValue = "本月") String period) {
        
        Long userId = extractUserId(authentication);
        
        // 获取学生统计数据
        StudentDashboardStats stats = statsService.studentDashboard(userId);
        
        // 计算学习时长（从 studyHours 列表求和）
        long totalMinutes = 0;
        if (stats.studyHours() != null) {
            for (Double hours : stats.studyHours()) {
                totalMinutes += (long) (hours * 60);
            }
        }
        
        // 构建报告数据
        StudentReportData data = new StudentReportData(
            "学生",
            period,
            (int) stats.totalAssignments(),
            (int) stats.gradedAssignments(),
            totalMinutes,
            stats.submissionRate(),
            (int) stats.totalAssignments(),
            (int) stats.submittedAssignments(),
            stats.gradedRate(),
            new ArrayList<>()
        );

        byte[] content = reportExportService.exportStudentReport(data);
        String filename = "学习报告_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd")) + ".docx";
        
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, 
                "attachment; filename=\"" + URLEncoder.encode(filename, StandardCharsets.UTF_8) + "\"")
            .contentType(MediaType.APPLICATION_OCTET_STREAM)
            .body(content);
    }

    /**
     * 导出学生学习分析 CSV。
     */
    @GetMapping("/student/analytics")
    @PreAuthorize("hasAuthority('STUDENT')")
    public ResponseEntity<byte[]> exportStudentAnalytics(
        Authentication authentication,
        @RequestParam(value = "start", required = false) String start,
        @RequestParam(value = "end", required = false) String end
    ) {
        Long userId = extractUserId(authentication);
        MyStatsView overview = statsService.myStats(userId);
        StudentDashboardStats dashboard = statsService.studentDashboard(userId);

        StringBuilder csv = new StringBuilder();
        csv.append("指标,值\n");
        csv.append("在学课程数,").append(overview.enrolled()).append('\n');
        csv.append("已完成章节数,").append(overview.finished()).append('\n');
        csv.append("累计学习时长(小时),").append(overview.hours()).append('\n');
        csv.append("已记录章节平均进度,").append(overview.averageProgress() == null ? "N/A" : overview.averageProgress()).append('\n');
        csv.append("已选课程同伴已记录章节平均进度,").append(overview.cohortAverageProgress() == null ? "N/A" : overview.cohortAverageProgress()).append('\n');
        csv.append("作业总数,").append(dashboard.totalAssignments()).append('\n');
        csv.append("已提交作业数,").append(dashboard.submittedAssignments()).append('\n');
        csv.append("已批改作业数,").append(dashboard.gradedAssignments()).append('\n');
        csv.append("待提交作业数,").append(dashboard.pendingAssignments()).append('\n');
        csv.append("作业提交率,").append(dashboard.submissionRate()).append('\n');
        csv.append("作业批改完成率,").append(dashboard.gradedRate()).append('\n');
        csv.append("AI 会话数,").append(dashboard.aiSessionCount()).append('\n');
        csv.append("AI 会话占比,").append(dashboard.aiSessionRatio()).append('\n');

        csv.append('\n').append("日期,学习时长(小时)\n");
        int dateSize = dashboard.studyDates() == null ? 0 : dashboard.studyDates().size();
        int hourSize = dashboard.studyHours() == null ? 0 : dashboard.studyHours().size();
        int totalRows = Math.max(dateSize, hourSize);
        for (int i = 0; i < totalRows; i++) {
            String date = i < dateSize ? dashboard.studyDates().get(i) : "";
            Double hours = i < hourSize ? dashboard.studyHours().get(i) : 0D;
            csv.append(date).append(',').append(hours == null ? 0 : hours).append('\n');
        }

        csv.append('\n').append("高频课程标签\n");
        if (dashboard.topCourseTags() != null) {
            for (String tag : dashboard.topCourseTags()) {
                if (tag == null || tag.isBlank()) {
                    continue;
                }
                csv.append(csvEscape(tag)).append('\n');
            }
        }

        String filename = "student_analytics_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd")) + ".csv";
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"" + URLEncoder.encode(filename, StandardCharsets.UTF_8) + "\"")
            .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
            .body(csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 导出教师教学分析报告。
     */
    @GetMapping("/teacher/report")
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    public ResponseEntity<byte[]> exportTeacherReport(
            Authentication authentication,
            @RequestParam(defaultValue = "本月") String period) {
        
        Long userId = extractUserId(authentication);
        
        // 获取教师统计数据
        TeacherDashboardStats stats = statsService.teacherDashboard(userId);
        
        // 构建报告数据
        int classCount = stats.classes() != null ? stats.classes().size() : 0;
        int pendingGrade = (int) (stats.totalSubmissions() - stats.totalGraded());
        int aiGraded = (int) (stats.aiGradingRatio() * stats.totalGraded() / 100);
        
        TeacherReportData data = new TeacherReportData(
            "教师",
            period,
            classCount,
            (int) stats.totalExpectedSubmissions(),
            classCount,
            stats.overallSubmissionRate(),
            (int) stats.totalAssignments(),
            pendingGrade,
            aiGraded,
            stats.overallGradedRate(),
            new ArrayList<>()
        );

        byte[] content = reportExportService.exportTeacherReport(data);
        String filename = "教学分析报告_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd")) + ".docx";
        
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"" + URLEncoder.encode(filename, StandardCharsets.UTF_8) + "\"")
            .contentType(MediaType.APPLICATION_OCTET_STREAM)
            .body(content);
    }

    /**
     * 导出教师分析 CSV（兼容前端 /api/export/analytics）。
     */
    @GetMapping("/analytics")
    @PreAuthorize("hasAnyAuthority('TEACHER','ADMIN')")
    public ResponseEntity<byte[]> exportAnalytics(
        Authentication authentication,
        @RequestParam(value = "start", required = false) String start,
        @RequestParam(value = "end", required = false) String end
    ) {
        Long userId = extractUserId(authentication);
        LocalDate startDate = parseDate(start);
        LocalDate endDate = parseDate(end);
        TeacherReport report = statsService.teacherReport(userId, startDate, endDate);

        StringBuilder csv = new StringBuilder();
        csv.append("指标,值\n");
        if (report != null && report.summary() != null) {
            TeacherReport.TeacherReportSummary summary = report.summary();
            csv.append("总课程数,").append(summary.totalCourses()).append('\n');
            csv.append("活跃课程数,").append(summary.activeCourses()).append('\n');
            csv.append("总班级数,").append(summary.totalClasses()).append('\n');
            csv.append("活跃班级数,").append(summary.activeClasses()).append('\n');
            csv.append("作业完成率,").append(summary.assignmentCompletionRate()).append('\n');
            csv.append("AI批改采用率,").append(summary.aiGradingAdoptionRate()).append('\n');
            csv.append("学生总数,").append(summary.totalStudents()).append('\n');
            csv.append("风险学生数,").append(summary.riskStudents()).append('\n');
            csv.append("风险占比,").append(summary.riskRatio()).append('\n');
        }
        csv.append('\n').append("风险学生ID,昵称,最近活跃,风险标记\n");
        if (report != null && report.riskStudents() != null) {
            for (TeacherReport.RiskStudent student : report.riskStudents()) {
                csv.append(student.userId() == null ? "" : student.userId()).append(',')
                    .append(csvEscape(student.nickname())).append(',')
                    .append(student.lastActiveAt() == null ? "" : student.lastActiveAt()).append(',')
                    .append(csvEscape(student.riskFlags())).append('\n');
            }
        }

        String filename = "analytics_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd")) + ".csv";
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"" + URLEncoder.encode(filename, StandardCharsets.UTF_8) + "\"")
            .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
            .body(csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    private Long extractUserId(Authentication authentication) {
        UserDetails details = (UserDetails) authentication.getPrincipal();
        return Long.valueOf(details.getUsername());
    }

    private LocalDate parseDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return LocalDate.parse(raw);
    }

    private String csvEscape(String value) {
        if (value == null) {
            return "";
        }
        // P2-03: 防范 CSV 公式注入（Excel / LibreOffice Calc）
        String sanitized = value;
        if (!sanitized.isEmpty()) {
            char first = sanitized.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                sanitized = "'" + sanitized;
            }
        }
        String escaped = sanitized.replace("\"", "\"\"");
        if (escaped.contains(",") || escaped.contains("\"") || escaped.contains("\n") || escaped.contains("\r")) {
            return "\"" + escaped + "\"";
        }
        return escaped;
    }
}
