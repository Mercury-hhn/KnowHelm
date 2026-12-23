package com.example.learning.modules.learn.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * 学习进度更新请求体。
 */
public record UpdateProgressRequest(
    @NotNull(message = "课程 ID 不能为空") Long courseId,
    @NotNull(message = "章节 ID 不能为空") Long sectionId,
    @NotNull(message = "进度不能为空") @Min(0) Integer progress
) {}
