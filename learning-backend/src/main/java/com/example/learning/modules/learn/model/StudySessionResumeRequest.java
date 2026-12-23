package com.example.learning.modules.learn.model;
import lombok.Data;


import java.time.LocalDateTime;

/**
 * 学习会话恢复请求。
 */
@Data
public class StudySessionResumeRequest {

    private LocalDateTime resumeAt;
}
