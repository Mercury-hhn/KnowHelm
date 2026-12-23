package com.example.learning.ai;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@Data
@TableName("ai_assistant_activity")
public class AssistantActivity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long turnId;

    private Integer sequence;

    private Integer attempt;

    private String type;

    private String status;

    private String summary;

    private Long durationMs;

    private Integer sourceCount;

    private String failureCode;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
