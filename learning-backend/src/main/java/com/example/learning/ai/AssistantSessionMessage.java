package com.example.learning.ai;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@Data
@TableName("ai_assistant_message")
public class AssistantSessionMessage {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long sessionId;

    private String role;

    private String content;

    private String evidence;

    private Long turnId;

    private Integer turnOrdinal;

    private LocalDateTime createdAt;
}
