package com.example.learning.ai;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@Data
@TableName("ai_assistant_memory_usage")
public class AssistantMemoryUsage {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long memoryId;

    private Long userId;

    private Long courseId;

    private Long sessionId;

    private String turnId;

    private String activityType;

    private LocalDateTime usedAt;
}
