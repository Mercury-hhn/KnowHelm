package com.example.learning.modules.report;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.modules.export.ReportExportService;
import com.example.learning.modules.stats.StatsService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 周期性学习报告邮件：每周一 9:00 给学生发学习报告，9:30 给教师发教学报告。
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "spring.mail.host")
public class ScheduledReportService {

    private final UserMapper userMapper;
    private final StatsService statsService;
    private final ReportExportService reportExportService;
    private final JavaMailSender mailSender;

    @Value("${spring.mail.username:no-reply@learning.app}")
    private String fromAddress;

    @Scheduled(cron = "0 0 9 ? * MON")
    public void sendWeeklyStudentReports() {
        List<User> students = userMapper.selectList(
            new LambdaQueryWrapper<User>().eq(User::getRole, "STUDENT")
                .isNotNull(User::getEmail));
        log.info("[REPORT] Sending weekly student reports to {} students", students.size());
        for (User student : students) {
            try {
                sendStudentReport(student);
            } catch (Exception e) {
                log.warn("[REPORT] Failed to send student report to uid={}: {}", student.getId(), e.getMessage());
            }
        }
    }

    @Scheduled(cron = "0 30 9 ? * MON")
    public void sendWeeklyTeacherReports() {
        List<User> teachers = userMapper.selectList(
            new LambdaQueryWrapper<User>().eq(User::getRole, "TEACHER")
                .isNotNull(User::getEmail));
        log.info("[REPORT] Sending weekly teacher reports to {} teachers", teachers.size());
        for (User teacher : teachers) {
            try {
                sendTeacherReport(teacher);
            } catch (Exception e) {
                log.warn("[REPORT] Failed to send teacher report to uid={}: {}", teacher.getId(), e.getMessage());
            }
        }
    }

    public void sendStudentReport(User student) throws Exception {
        var stats = statsService.studentDashboard(student.getId());
        double totalMinutes = stats.studyHours() == null ? 0D :
            stats.studyHours().stream().mapToDouble(h -> h == null ? 0D : h * 60).sum();
        var data = new ReportExportService.StudentReportData(
            student.getNickname() != null ? student.getNickname() : student.getUsername(),
            "本周",
            0,
            0,
            (long) totalMinutes,
            stats.submissionRate(),
            (int) stats.totalAssignments(),
            (int) stats.submittedAssignments(),
            0.0,
            List.of()
        );
        byte[] docBytes = reportExportService.exportStudentReport(data);
        sendEmail(student.getEmail(), "【学习平台】本周学习报告", "请查看附件中的本周学习报告。", docBytes,
            "student_report.docx");
    }

    public void sendTeacherReport(User teacher) throws Exception {
        var data = new ReportExportService.TeacherReportData(
            teacher.getNickname() != null ? teacher.getNickname() : teacher.getUsername(),
            "本周",
            0, 0, 0, 0.0, 0, 0, 0, 0.0,
            List.of()
        );
        byte[] docBytes = reportExportService.exportTeacherReport(data);
        sendEmail(teacher.getEmail(), "【学习平台】本周教学报告", "请查看附件中的本周教学报告。", docBytes,
            "teacher_report.docx");
    }

    private void sendEmail(String to, String subject, String text, byte[] attachment, String filename) throws Exception {
        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        helper.setFrom(fromAddress);
        helper.setTo(to);
        helper.setSubject(subject);
        helper.setText(text);
        helper.addAttachment(filename, () -> new java.io.ByteArrayInputStream(attachment));
        mailSender.send(message);
        log.info("[REPORT] Sent {} to {}", filename, to);
    }
}
