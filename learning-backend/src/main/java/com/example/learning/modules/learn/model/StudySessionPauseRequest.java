package com.example.learning.modules.learn.model;
import lombok.Data;


import java.time.LocalDateTime;

/**
 * 学习会话暂停请求。
 */
@Data
public class StudySessionPauseRequest {

    private LocalDateTime pauseAt;
}
