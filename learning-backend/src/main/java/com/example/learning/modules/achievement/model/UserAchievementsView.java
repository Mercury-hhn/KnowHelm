package com.example.learning.modules.achievement.model;

import java.util.List;

/**
 * 用户成就汇总视图。
 */
public record UserAchievementsView(List<AchievementProgressView> achievements,
                                  int totalPoints,
                                  int unlockedCount,
                                  int totalCount) {
}
