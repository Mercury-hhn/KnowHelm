package com.example.learning.modules.learn.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 学习路径节点进度更新请求。
 */
public record LearningPathProgressUpdateRequest(
    @NotNull(message = "章节 ID 不能为空") Long sectionId,
    @NotBlank(message = "状态不能为空") String status,
    Integer score
) {
}
