package com.example.learning.modules.learn.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 学习路径实体。
 */
@Data
@TableName("learning_path")
public class LearningPath {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long courseId;

    /** AI_RECOMMENDED / CUSTOM / DEFAULT */
    private String pathType;

    /** JSON格式存储路径节点 */
    private String pathData;

    private Integer totalPoints;

    private Integer completedPoints;

    /** AI推荐理由 */
    private String aiReason;

    /** AI置信度 */
    private Double aiConfidence;

    /** ACTIVE / COMPLETED / ABANDONED */
    private String status;

    /** 乐观锁版本号（V38） */
    private Integer version;

    private LocalDateTime startedAt;

    private LocalDateTime completedAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
