package com.example.learning.modules.profile.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 教师画像表实体。
 */
@Data
@TableName("teacher_profile")
public class TeacherProfile {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Integer totalClasses;

    private Integer totalLearners;

    private Double avgGradingDelayHours;

    @TableField("active_classrooms_30d")
    private Integer activeClassrooms30d;

    private Integer aiReviewSessions;

    private Double responseMedianMinutes;

    private Double satisfactionScore;

    private LocalDateTime lastActiveAt;

    private String teachingStyle;

    private String focusTags;

    private String assistantUsage;

    private String preferences;

    private String highlights;

    private String alerts;

    private Double aiGradingRatio;

    private String activeClassRank;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
