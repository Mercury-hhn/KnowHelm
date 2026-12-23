package com.example.learning.modules.quiz.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@Data
@TableName("quiz_question")
public class QuizQuestion {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long quizId;
    private String type; // SINGLE / MULTI / SHORT
    private String content;
    private String options; // JSON array string
    private String answer;  // JSON: array for MULTI, string for SINGLE/SHORT
    private Integer score;
    private Integer sort;
}
