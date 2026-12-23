package com.example.learning.modules.profile.event;

/**
 * 用户画像刷新事件：用于请求异步刷新学生画像。
 */
public record UserProfileRefreshEvent(Long userId) {
}
