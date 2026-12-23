package com.example.learning.modules.stats.model;

import java.util.List;

/**
 * 排行榜响应视图。
 */
public record LeaderboardResponseView(
    List<LeaderboardEntryView> rankings,
    LeaderboardEntryView currentUser
) {
}
