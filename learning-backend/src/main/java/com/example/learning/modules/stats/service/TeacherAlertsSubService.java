package com.example.learning.modules.stats.service;

import com.example.learning.modules.classroom.entity.ClassActivityLog;
import com.example.learning.modules.classroom.mapper.ClassActivityLogMapper;
import com.example.learning.modules.profile.entity.TeacherProfile;
import com.example.learning.modules.profile.mapper.TeacherProfileMapper;
import com.example.learning.modules.profile.model.TeacherAlertSettings;
import com.example.learning.modules.stats.model.TeacherAlerts;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 教师告警子服务：负责告警阈值配置解析与告警日志查询。
 */
@Slf4j
@Service
public class TeacherAlertsSubService {

    private final ClassActivityLogMapper classActivityLogMapper;
    private final TeacherProfileMapper teacherProfileMapper;
    private final ObjectMapper objectMapper;

    public TeacherAlertsSubService(ClassActivityLogMapper classActivityLogMapper,
                                  TeacherProfileMapper teacherProfileMapper,
                                  ObjectMapper objectMapper) {
        this.classActivityLogMapper = classActivityLogMapper;
        this.teacherProfileMapper = teacherProfileMapper;
        this.objectMapper = objectMapper;
    }

    /**
     * 解析教师告警阈值配置，若为空或解析失败则返回默认配置。
     */
    public TeacherAlertSettings resolveAlertSettings(Long teacherId) {
        if (teacherId == null) {
            return new TeacherAlertSettings();
        }
        TeacherProfile profile = teacherProfileMapper.selectOne(new LambdaQueryWrapper<TeacherProfile>()
            .eq(TeacherProfile::getUserId, teacherId)
            .last("LIMIT 1"));
        if (profile == null || profile.getAlerts() == null || profile.getAlerts().isBlank()) {
            return new TeacherAlertSettings();
        }
        try {
            return objectMapper.readValue(profile.getAlerts(), TeacherAlertSettings.class);
        } catch (JsonProcessingException e) {
            log.warn("[STATS][ALERT] parse alert settings failed | teacher={} | msg={}", teacherId, e.getMessage());
            return new TeacherAlertSettings();
        }
    }

    /**
     * 教师画像告警列表及阈值配置。
     */
    public TeacherAlerts teacherAlerts(Long teacherId, int limit) {
        if (teacherId == null) {
            return TeacherAlerts.empty();
        }
        int resolvedLimit = Math.max(1, Math.min(limit, 20));
        TeacherAlertSettings settings = resolveAlertSettings(teacherId);
        LambdaQueryWrapper<ClassActivityLog> wrapper = new LambdaQueryWrapper<ClassActivityLog>()
            .eq(ClassActivityLog::getUserId, teacherId)
            .likeRight(ClassActivityLog::getActivityType, "ALERT_")
            .orderByDesc(ClassActivityLog::getOccurredAt)
            .last("LIMIT " + resolvedLimit);
        List<ClassActivityLog> logs = classActivityLogMapper.selectList(wrapper);
        List<TeacherAlerts.AlertItem> alerts = logs.stream()
            .map(item -> new TeacherAlerts.AlertItem(
                item.getActivityType(),
                item.getTitle(),
                item.getSummary(),
                item.getImportance(),
                item.getOccurredAt(),
                item.getPayload()))
            .toList();
        return new TeacherAlerts(settings, alerts);
    }
}
