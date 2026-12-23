package com.example.learning.modules.learn.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;

import java.time.LocalDateTime;

/**
 * 学习路径进度实体。
 * P1-9 FIX: Added @Version for optimistic locking to prevent lost updates
 */
@Data
@TableName("learning_path_progress")
public class LearningPathProgress {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long pathId;

    private Long knowledgePointId;

    private Long sectionId;

    /** PENDING / IN_PROGRESS / COMPLETED / SKIPPED */
    private String status;

    private Integer score;

    private Integer timeSpentSeconds;

    private LocalDateTime completedAt;

    private LocalDateTime createdAt;

    /**
     * P1-9 FIX: Optimistic lock version field
     * Prevents concurrent updates from overwriting each other
     */
    @Version
    private Integer version;
}
