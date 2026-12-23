package com.example.learning.ai;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@Data
@TableName("ai_assistant_turn")
public class AssistantTurn {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long sessionId;

    private String requestId;

    private String status;

    private String question;

    private String answer;

    private String resultPayload;

    private String failureCode;

    private String attachedRefsJson;

    private String readingContextJson;

    private String partialContent;

    private String finishReason;

    private Long continuationOfTurnId;

    private LocalDateTime lastFlushedAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    private LocalDateTime completedAt;
}
