package com.example.learning.modules.learn.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 知识点掌握度快照。
 */
@Data
@TableName("knowledge_mastery")
public class KnowledgeMastery {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long courseId;

    private Long sectionId;

    private Long knowledgePointId;

    private Double masteryScore;

    private Long studySeconds;

    private Integer correctCount;

    private Integer wrongCount;

    private Integer reviewCount;

    private String lastSource;

    private LocalDateTime lastEventAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
