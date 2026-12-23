package com.example.learning.modules.stats.model;

/**
 * 用户维度聚合指标。
 */
public class UserMetricValue {

    private Long userId;
    private Double value;

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Double getValue() {
        return value;
    }

    public void setValue(Double value) {
        this.value = value;
    }
}
