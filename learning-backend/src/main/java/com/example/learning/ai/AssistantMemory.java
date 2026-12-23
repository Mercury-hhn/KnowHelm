package com.example.learning.ai;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@Data
@TableName("ai_assistant_memory")
public class AssistantMemory {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long courseId;

    private String scopeType;

    private String status;

    private String content;

    private Long sourceSessionId;

    private Long sourceMessageId;

    private String sourceTurnId;

    private String memoryLayer;

    private String sourceType;

    private Long sourceRefId;

    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private String evidenceIdsJson;

    private Double confidence;

    private Integer useCount;

    private LocalDateTime lastUsedAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    private LocalDateTime deletedAt;
}
