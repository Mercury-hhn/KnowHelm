package com.example.learning.modules.learn.model;

/**
 * 错题统计返回值。
 */
public record WrongQuestionStatsView(Long total,
                                    Long mastered,
                                    Long unmastered,
                                    Long masteryRate) {
}
