package com.example.learning.modules.learn.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 错题记录实体
 */
@Data
@TableName("wrong_question")
public class WrongQuestion {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户ID */
    private Long userId;

    /** 课程ID */
    private Long courseId;

    /** 来源作业ID */
    private Long assignmentId;

    /** 题目内容 */
    private String questionContent;

    /** 正确答案 */
    private String correctAnswer;

    /** 用户错误答案 */
    private String userAnswer;

    /** AI解析 */
    private String explanation;

    /** 是否已掌握 */
    private Boolean mastered;

    /** 复习次数 */
    private Integer reviewCount;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 最后复习时间 */
    private LocalDateTime lastReviewedAt;
}
