package com.example.learning.modules.stats.service;

import com.example.learning.modules.profile.model.TeacherAlertSettings;
import com.example.learning.modules.stats.model.TeacherReport;

/**
 * 教师告警服务：根据教师报表关键指标触发站内提醒或订阅通知。
 */
public interface TeacherAlertService {

    /**
     * 根据报表摘要与教师配置的阈值产生告警。
     *
     * @param teacherId 当前教师 ID
     * @param summary   报表核心指标
     * @param settings  教师配置的阈值设置
     */
    void publishAlerts(Long teacherId,
                       TeacherReport.TeacherReportSummary summary,
                       TeacherAlertSettings settings);
}
