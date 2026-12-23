package com.example.learning.modules.knowledge.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 知识关系
 */
@Data
@TableName("knowledge_relation")
public class KnowledgeRelation {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long sourceId;

    private Long targetId;

    /**
     * 关系类型: prerequisite, related, extends, contains
     */
    private String relationType;

    /**
     * 关系强度 0.0-1.0
     */
    private Double strength;

    private LocalDateTime createdAt;
}
