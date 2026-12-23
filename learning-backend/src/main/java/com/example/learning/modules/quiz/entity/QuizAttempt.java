package com.example.learning.modules.quiz.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@Data
@TableName("quiz_attempt")
public class QuizAttempt {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long quizId;
    private Long userId;
    private String answers; // JSON: {questionId: answer}
    private Integer score;
    private String status; // IN_PROGRESS / PENDING_REVIEW / SUBMITTED
    private String feedback;
    private Long gradedBy;
    private LocalDateTime gradedAt;
    private LocalDateTime startedAt;
    private LocalDateTime submittedAt;
    /** Server-calculated countdown on start/resume; never persisted. */
    @TableField(exist = false)
    private Long remainingSeconds;
}
