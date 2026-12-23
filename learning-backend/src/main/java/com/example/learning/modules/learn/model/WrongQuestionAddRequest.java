package com.example.learning.modules.learn.model;
import lombok.Data;


/**
 * 添加错题请求。
 */
@Data
public class WrongQuestionAddRequest {

    private Long courseId;
    private Long assignmentId;
    private String questionContent;
    private String correctAnswer;
    private String userAnswer;
}
