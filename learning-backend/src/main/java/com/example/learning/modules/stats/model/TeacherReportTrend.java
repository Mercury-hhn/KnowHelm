package com.example.learning.modules.stats.model;

import java.util.List;

/**
 * 教师运营报表趋势数据：按日展示课堂互动、作业提交/批改与学习时长。
 */
public record TeacherReportTrend(List<String> dates,
                                 List<Long> submissions,
                                 List<Long> graded,
                                 List<Long> activities,
                                 List<Long> studySeconds) {
}
