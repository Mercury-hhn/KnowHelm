package com.example.learning.modules.classroom.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 班级活动日志，用于驱动教师/学生工作台的活动流。
 */
@Data
@TableName("class_activity_log")
public class ClassActivityLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long classId;

    private Long courseId;

    private Long userId;

    private String activityType;

    private String title;

    private String summary;

    private String payload;

    private Integer importance;

    private LocalDateTime occurredAt;

    private LocalDateTime createdAt;
}
