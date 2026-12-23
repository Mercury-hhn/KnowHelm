package com.example.learning.modules.achievement.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * 手动触发成就检查请求。
 */
public record AchievementCheckRequest(@NotBlank String category,
                                     @Min(0) int value) {
}
