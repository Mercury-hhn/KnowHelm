package com.example.learning.modules.stats.model;

/**
 * 排行榜条目视图。
 */
public record LeaderboardEntryView(
    Long userId,
    String username,
    String avatar,
    int value,
    int rank,
    int trend,
    boolean isCurrentUser
) {
}
