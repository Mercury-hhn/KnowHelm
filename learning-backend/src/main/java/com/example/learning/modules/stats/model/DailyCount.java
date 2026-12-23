package com.example.learning.modules.stats.model;

import java.time.LocalDate;

/**
 * 简单的日粒度计数模型。
 */
public class DailyCount {

    private LocalDate statDate;
    private Long count;

    public LocalDate getStatDate() {
        return statDate;
    }

    public void setStatDate(LocalDate statDate) {
        this.statDate = statDate;
    }

    public Long getCount() {
        return count;
    }

    public void setCount(Long count) {
        this.count = count;
    }
}
