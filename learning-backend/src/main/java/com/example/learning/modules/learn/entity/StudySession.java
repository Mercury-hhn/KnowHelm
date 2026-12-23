package com.example.learning.modules.learn.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 学习会话实体，记录学生在课程/资源中的学习时长。
 */
@Data
@TableName("study_session")
public class StudySession {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long courseId;

    private Long sectionId;

    private Long resourceId;

    /**
     * 会话来源，例如 "course", "section", "resource", "assistant" 等。
     */
    private String source;

    private StudySessionStatus status;

    private LocalDateTime startAt;

    private LocalDateTime endAt;

    /**
     * 实际学习时长，单位：秒。
     */
    private Integer durationSeconds;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
