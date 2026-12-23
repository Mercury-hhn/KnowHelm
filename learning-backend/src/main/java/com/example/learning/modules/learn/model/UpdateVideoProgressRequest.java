package com.example.learning.modules.learn.model;

import jakarta.validation.constraints.NotNull;

/**
 * 视频播放进度更新请求体。
 */
public record UpdateVideoProgressRequest(
    @NotNull(message = "当前播放时间不能为空") Double currentTime,
    @NotNull(message = "视频总时长不能为空") Double duration,
    Boolean completed,
    Long courseId
) {
    /**
     * 是否已完成，默认为 false。
     */
    public boolean isCompleted() {
        return completed != null && completed;
    }
}
