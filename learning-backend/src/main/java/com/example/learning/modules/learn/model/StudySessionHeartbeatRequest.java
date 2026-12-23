package com.example.learning.modules.learn.model;
import lombok.Data;


import java.time.LocalDateTime;

/**
 * 学习会话心跳请求。
 */
@Data
public class StudySessionHeartbeatRequest {

    private LocalDateTime heartbeatAt;
}
