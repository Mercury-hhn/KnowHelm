package com.example.learning.modules.learn.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 知识点掌握度事件流水。
 */
@Data
@TableName("knowledge_mastery_event")
public class KnowledgeMasteryEvent {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long courseId;

    private Long sectionId;

    private Long knowledgePointId;

    private String sourceType;

    private Long sourceId;

    private Double deltaScore;

    private String payload;

    private LocalDateTime eventTime;

    private LocalDateTime createdAt;
}
