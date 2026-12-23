package com.example.learning.modules.export;

import com.example.learning.common.exception.BizException;
import org.apache.poi.xwpf.usermodel.*;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * 报表导出服务：支持生成学习统计、成绩报告等文档。
 * 使用 POI 生成 Word/PDF 格式报表。
 */
@Service
public class ReportExportService {

    private static final DateTimeFormatter DATETIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    /**
     * 导出学生学习报告。
     */
    public byte[] exportStudentReport(StudentReportData data) {
        try (XWPFDocument document = new XWPFDocument(); 
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            
            // 标题
            XWPFParagraph title = document.createParagraph();
            title.setAlignment(ParagraphAlignment.CENTER);
            XWPFRun titleRun = title.createRun();
            titleRun.setText("学习报告");
            titleRun.setBold(true);
            titleRun.setFontSize(24);
            titleRun.addBreak();

            // 基本信息
            addSection(document, "基本信息");
            addKeyValue(document, "学生姓名", data.studentName());
            addKeyValue(document, "报告日期", LocalDateTime.now().format(DATE_FMT));
            addKeyValue(document, "统计周期", data.period());
            document.createParagraph();

            // 学习统计
            addSection(document, "学习统计");
            addKeyValue(document, "已报名课程", String.valueOf(data.enrolledCourses()));
            addKeyValue(document, "已完成课程", String.valueOf(data.completedCourses()));
            addKeyValue(document, "总学习时长", formatDuration(data.totalStudyMinutes()));
            addKeyValue(document, "平均进度", String.format("%.1f%%", data.averageProgress()));
            document.createParagraph();

            // 作业统计
            addSection(document, "作业统计");
            addKeyValue(document, "总作业数", String.valueOf(data.totalAssignments()));
            addKeyValue(document, "已完成", String.valueOf(data.completedAssignments()));
            addKeyValue(document, "平均分数", String.format("%.1f", data.averageScore()));
            document.createParagraph();

            // 课程明细表格
            if (data.courseDetails() != null && !data.courseDetails().isEmpty()) {
                addSection(document, "课程明细");
                XWPFTable table = document.createTable(data.courseDetails().size() + 1, 4);
                
                // 表头
                setTableCell(table, 0, 0, "课程名称");
                setTableCell(table, 0, 1, "进度");
                setTableCell(table, 0, 2, "学习时长");
                setTableCell(table, 0, 3, "状态");
                
                // 数据行
                int row = 1;
                for (CourseDetail detail : data.courseDetails()) {
                    setTableCell(table, row, 0, detail.courseName());
                    setTableCell(table, row, 1, String.format("%.1f%%", detail.progress()));
                    setTableCell(table, row, 2, formatDuration(detail.studyMinutes()));
                    setTableCell(table, row, 3, detail.status());
                    row++;
                }
            }

            // 页脚
            document.createParagraph();
            XWPFParagraph footer = document.createParagraph();
            footer.setAlignment(ParagraphAlignment.CENTER);
            XWPFRun footerRun = footer.createRun();
            footerRun.setText("生成时间: " + LocalDateTime.now().format(DATETIME_FMT));
            footerRun.setFontSize(10);
            footerRun.setColor("888888");

            document.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new BizException(500, "报告生成失败: " + e.getMessage());
        }
    }

    /**
     * 导出教师教学报告。
     */
    public byte[] exportTeacherReport(TeacherReportData data) {
        try (XWPFDocument document = new XWPFDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            // 标题
            XWPFParagraph title = document.createParagraph();
            title.setAlignment(ParagraphAlignment.CENTER);
            XWPFRun titleRun = title.createRun();
            titleRun.setText("教学分析报告");
            titleRun.setBold(true);
            titleRun.setFontSize(24);
            titleRun.addBreak();

            // 基本信息
            addSection(document, "报告概览");
            addKeyValue(document, "教师姓名", data.teacherName());
            addKeyValue(document, "报告日期", LocalDateTime.now().format(DATE_FMT));
            addKeyValue(document, "统计周期", data.period());
            document.createParagraph();

            // 教学统计
            addSection(document, "教学统计");
            addKeyValue(document, "课程数量", String.valueOf(data.courseCount()));
            addKeyValue(document, "学生人数", String.valueOf(data.studentCount()));
            addKeyValue(document, "班级数量", String.valueOf(data.classCount()));
            addKeyValue(document, "平均完成率", String.format("%.1f%%", data.avgCompletionRate()));
            document.createParagraph();

            // 作业批改统计
            addSection(document, "作业批改");
            addKeyValue(document, "布置作业数", String.valueOf(data.assignmentCount()));
            addKeyValue(document, "待批改数", String.valueOf(data.pendingGradeCount()));
            addKeyValue(document, "AI辅助批改", String.valueOf(data.aiGradedCount()));
            addKeyValue(document, "批改效率", String.format("%.1f%%", data.gradingEfficiency()));
            document.createParagraph();

            // 学生风险预警
            if (data.atRiskStudents() != null && !data.atRiskStudents().isEmpty()) {
                addSection(document, "风险学生预警");
                XWPFTable table = document.createTable(data.atRiskStudents().size() + 1, 3);
                setTableCell(table, 0, 0, "学生姓名");
                setTableCell(table, 0, 1, "当前进度");
                setTableCell(table, 0, 2, "风险原因");
                
                int row = 1;
                for (AtRiskStudent student : data.atRiskStudents()) {
                    setTableCell(table, row, 0, student.name());
                    setTableCell(table, row, 1, String.format("%.1f%%", student.progress()));
                    setTableCell(table, row, 2, student.reason());
                    row++;
                }
            }

            // 页脚
            document.createParagraph();
            XWPFParagraph footer = document.createParagraph();
            footer.setAlignment(ParagraphAlignment.CENTER);
            XWPFRun footerRun = footer.createRun();
            footerRun.setText("学习通 - 智能教学分析平台 | " + LocalDateTime.now().format(DATETIME_FMT));
            footerRun.setFontSize(10);
            footerRun.setColor("888888");

            document.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new BizException(500, "报告生成失败: " + e.getMessage());
        }
    }

    private void addSection(XWPFDocument document, String title) {
        XWPFParagraph p = document.createParagraph();
        XWPFRun run = p.createRun();
        run.setText(title);
        run.setBold(true);
        run.setFontSize(16);
        run.setColor("333333");
    }

    private void addKeyValue(XWPFDocument document, String key, String value) {
        XWPFParagraph p = document.createParagraph();
        XWPFRun keyRun = p.createRun();
        keyRun.setText(key + ": ");
        keyRun.setBold(true);
        XWPFRun valueRun = p.createRun();
        valueRun.setText(value);
    }

    private void setTableCell(XWPFTable table, int row, int col, String text) {
        XWPFTableRow tableRow = table.getRow(row);
        if (tableRow == null) return;
        XWPFTableCell cell = tableRow.getCell(col);
        if (cell == null) return;
        cell.setText(text);
    }

    private String formatDuration(long minutes) {
        if (minutes < 60) {
            return minutes + " 分钟";
        }
        long hours = minutes / 60;
        long mins = minutes % 60;
        return hours + " 小时 " + mins + " 分钟";
    }

    // ==================== Data Records ====================

    public record StudentReportData(
        String studentName,
        String period,
        int enrolledCourses,
        int completedCourses,
        long totalStudyMinutes,
        double averageProgress,
        int totalAssignments,
        int completedAssignments,
        double averageScore,
        List<CourseDetail> courseDetails
    ) {}

    public record CourseDetail(
        String courseName,
        double progress,
        long studyMinutes,
        String status
    ) {}

    public record TeacherReportData(
        String teacherName,
        String period,
        int courseCount,
        int studentCount,
        int classCount,
        double avgCompletionRate,
        int assignmentCount,
        int pendingGradeCount,
        int aiGradedCount,
        double gradingEfficiency,
        List<AtRiskStudent> atRiskStudents
    ) {}

    public record AtRiskStudent(
        String name,
        double progress,
        String reason
    ) {}
}
