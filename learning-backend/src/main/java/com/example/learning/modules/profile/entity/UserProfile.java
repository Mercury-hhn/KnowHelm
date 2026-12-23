package com.example.learning.modules.profile.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 学生画像表实体。
 */
@Data
@TableName("user_profile")
public class UserProfile {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long totalStudySeconds;

    private Integer completedCourses;

    private Long weeklyStudySeconds;

    private Long monthlyStudySeconds;

    @TableField("active_days_7d")
    private Integer activeDays7d;

    @TableField("active_days_30d")
    private Integer activeDays30d;

    private Double completionRate;

    private Double consistencyScore;

    private Integer streakDays;

    private LocalDateTime lastActiveAt;

    private Integer aiSessionCount;

    private Double aiSessionRatio;

    private String topCourseTags;

    private String preferredDifficulty;

    private String learningMotivation;

    private String learningStyle;

    private String recentStats;

    private String interests;

    private String weakTopics;

    private String riskFlags;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
