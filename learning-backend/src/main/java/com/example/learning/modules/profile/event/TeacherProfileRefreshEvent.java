package com.example.learning.modules.profile.event;

/**
 * 教师画像刷新事件：用于请求异步刷新教师画像。
 */
public record TeacherProfileRefreshEvent(Long teacherId) {
}
