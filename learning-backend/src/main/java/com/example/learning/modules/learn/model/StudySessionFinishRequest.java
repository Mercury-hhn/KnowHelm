package com.example.learning.modules.learn.model;
import lombok.Data;


import java.time.LocalDateTime;

/**
 * 学习会话结束请求。
 */
@Data
public class StudySessionFinishRequest {

    private LocalDateTime endAt;
    private String status;
}
