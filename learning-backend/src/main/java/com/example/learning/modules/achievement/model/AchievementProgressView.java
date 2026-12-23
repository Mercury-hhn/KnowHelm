package com.example.learning.modules.achievement.model;

import java.time.LocalDateTime;

/**
 * 成就进度视图：包含成就定义与用户进度。
 */
public record AchievementProgressView(Long id,
                                     String code,
                                     String name,
                                     String description,
                                     String icon,
                                     String category,
                                     String rarity,
                                     int points,
                                     int threshold,
                                     int progress,
                                     boolean unlocked,
                                     LocalDateTime unlockedAt) {
}
