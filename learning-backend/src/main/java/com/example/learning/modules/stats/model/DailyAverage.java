package com.example.learning.modules.stats.model;
import lombok.Data;


import java.time.LocalDate;

/**
 * 日均值模型：用于承载每日平均进度。
 */
@Data
public class DailyAverage {

    private LocalDate statDate;

    private Double avgValue;
}

