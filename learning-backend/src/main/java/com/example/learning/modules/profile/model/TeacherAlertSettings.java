package com.example.learning.modules.profile.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;

/**
 * 教师预警阈值设置：用于保存/读取教师画像中的告警配置。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class TeacherAlertSettings {

    @DecimalMin("0")
    @DecimalMax("100")
    private double completionThreshold = 80d;
    @DecimalMin("0")
    @DecimalMax("100")
    private double riskThreshold = 30d;

    public double getCompletionThreshold() {
        return completionThreshold;
    }

    @JsonSetter(nulls = Nulls.FAIL)
    public void setCompletionThreshold(double completionThreshold) {
        this.completionThreshold = completionThreshold;
    }

    public double getRiskThreshold() {
        return riskThreshold;
    }

    @JsonSetter(nulls = Nulls.FAIL)
    public void setRiskThreshold(double riskThreshold) {
        this.riskThreshold = riskThreshold;
    }
}
