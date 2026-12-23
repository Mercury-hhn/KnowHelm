package com.example.learning.modules.stats.model;

import java.time.LocalDate;

/**
 * 按天汇总的学习时长（秒）。
 */
public class DailyDuration {

    private LocalDate statDate;
    private Long totalSeconds;

    public LocalDate getStatDate() {
        return statDate;
    }

    public void setStatDate(LocalDate statDate) {
        this.statDate = statDate;
    }

    public Long getTotalSeconds() {
        return totalSeconds;
    }

    public void setTotalSeconds(Long totalSeconds) {
        this.totalSeconds = totalSeconds;
    }
}
