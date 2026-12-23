package com.example.learning.modules.learn.model;
import lombok.Data;


import java.time.LocalDateTime;

/**
 * 学习会话开始请求。
 */
@Data
public class StudySessionStartRequest {

    private Long courseId;
    private Long sectionId;
    private Long resourceId;
    private String source;
    private LocalDateTime startAt;
}
