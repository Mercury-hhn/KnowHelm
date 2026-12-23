package com.example.learning.modules.classroom.service;

import com.example.learning.modules.classroom.entity.ClassActivityLog;

import java.time.LocalDateTime;
import java.util.List;

public interface ClassActivityLogService {

    void append(ClassActivityLog log);

    void appendBatch(List<ClassActivityLog> logs);

    List<ClassActivityLog> queryLatest(Long classId, LocalDateTime since, int limit);

    QueryResult query(Long classId,
                      Long courseId,
                      String activityType,
                      LocalDateTime start,
                      LocalDateTime end,
                      int page,
                      int size);

    /**
     * 查询教师最近的告警记录（基于 activityType 过滤）。
     *
     * @param teacherId     教师 ID
     * @param activityTypes 告警类型列表，可为空（表示查询所有告警类型）
     * @param limit         最大返回条数
     * @return 告警列表，按发生时间倒序
     */
    List<ClassActivityLog> queryTeacherAlerts(Long teacherId, List<String> activityTypes, int limit);

    record QueryResult(List<ClassActivityLog> records, long total, int page, int size) {
    }
}
