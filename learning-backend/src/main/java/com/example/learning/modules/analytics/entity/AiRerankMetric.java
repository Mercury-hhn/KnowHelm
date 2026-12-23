package com.example.learning.modules.analytics.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@Data
@TableName("ai_rerank_metric")
public class AiRerankMetric {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long teacherId;

    private String scene;

    private String status;

    private Integer candidateCount;

    private Integer returnedCount;

    private Boolean adopted;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
