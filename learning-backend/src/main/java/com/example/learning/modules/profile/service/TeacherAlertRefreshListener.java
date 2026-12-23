package com.example.learning.modules.profile.service;
import lombok.Data;

import com.example.learning.modules.stats.StatsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 教师画像刷新监听器：刷新完成后触发教师报表计算，以便生成最新的告警提示。
 */
@Slf4j
@Component
@Data
@RequiredArgsConstructor
public class TeacherAlertRefreshListener implements ProfileRefreshListener {

    private final StatsService statsService;

    @Override
    public void onTeacherProfileRefreshed(Long teacherId) {
        if (teacherId == null) {
            return;
        }
        try {
            // 调用报表生成逻辑，内部会依据阈值触发 TeacherAlertService
            statsService.teacherReport(teacherId, null, null);
        } catch (Exception ex) {
            log.warn("[ProfileRefresh] failed to evaluate teacher alerts | teacher={}", teacherId, ex);
        }
    }
}
