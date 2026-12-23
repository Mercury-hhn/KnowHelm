package com.example.learning.modules.knowledge.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 知识实体
 */
@Data
@TableName("knowledge_entity")
public class KnowledgeEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long courseId;

    /**
     * 绑定章节ID（可空）。
     */
    private Long sectionId;

    /**
     * 绑定资源ID（可空）。
     */
    private Long resourceId;

    private String name;

    /**
     * 实体类型: concept, theorem, formula, example, definition
     */
    private String type;

    private String description;

    /**
     * 重要性评分 1-5
     */
    private Integer importance;

    /**
     * 向量嵌入 (存储为JSON字符串，实际使用时转为pgvector)
     */
    private String embedding;

    /**
     * 知识实体 pgvector 文本表示，用于语义检索。
     */
    private String embeddingVector;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
