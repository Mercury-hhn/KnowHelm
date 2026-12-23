package com.example.learning.modules.learn.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 知识点实体。
 */
@Data
@TableName("knowledge_point")
public class KnowledgePoint {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long sectionId;

    private Long courseId;

    private String name;

    private String description;

    /** 难度 1-5 */
    private Integer difficulty;

    /** 前置知识点ID数组 */
    private Long[] prerequisites;

    /** 预计学习时间（分钟） */
    private Integer estimatedMinutes;

    private String tags;

    private Integer sort;

    private LocalDateTime createdAt;
}
