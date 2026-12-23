package com.example.learning.modules.learn.entity;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * 学习会话状态。
 */
public enum StudySessionStatus {

    ACTIVE("ACTIVE"),
    PAUSED("PAUSED"),
    COMPLETED("COMPLETED"),
    TIMEOUT("TIMEOUT"),
    CANCELLED("CANCELLED");

    @EnumValue
    private final String value;

    StudySessionStatus(String value) {
        this.value = value;
    }

    @JsonValue
    public String getValue() {
        return value;
    }
}
