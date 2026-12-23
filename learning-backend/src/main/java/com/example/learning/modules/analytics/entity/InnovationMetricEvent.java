package com.example.learning.modules.analytics.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@Data
@TableName("innovation_metric_event")
public class InnovationMetricEvent {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long teacherId;

    private Long userId;

    private Long courseId;

    private String featureKey;

    private String eventType;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
