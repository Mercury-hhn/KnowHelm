package com.example.learning.modules.report;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.learning.common.model.ApiResponse;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 手动触发周报发送（ADMIN 权限）。
 */
@Slf4j
@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
@ConditionalOnBean(ScheduledReportService.class)
public class ReportTriggerController {

    private final ScheduledReportService scheduledReportService;
    private final UserMapper userMapper;

    @PreAuthorize("hasAuthority('ADMIN')")
    @PostMapping("/send-now")
    public ApiResponse<String> sendNow(@RequestParam(defaultValue = "student") String type) {
        String role = "teacher".equalsIgnoreCase(type) ? "TEACHER" : "STUDENT";
        List<User> users = userMapper.selectList(
            new LambdaQueryWrapper<User>().eq(User::getRole, role).isNotNull(User::getEmail));

        int sent = 0;
        int failed = 0;
        for (User user : users) {
            try {
                if ("TEACHER".equals(role)) {
                    scheduledReportService.sendTeacherReport(user);
                } else {
                    scheduledReportService.sendStudentReport(user);
                }
                sent++;
            } catch (Exception e) {
                log.warn("[REPORT] send-now failed for uid={}: {}", user.getId(), e.getMessage());
                failed++;
            }
        }
        return ApiResponse.ok(String.format("发送完成：成功 %d，失败 %d", sent, failed));
    }
}
