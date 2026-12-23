package com.example.learning.modules.course.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 课程 AI 助教配置，对应 course_ai_profile 表。
 */
@Data
@TableName("course_ai_profile")
public class CourseAiProfile {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long courseId;

    private Boolean enabled;

    private String personaName;

    private String personaDescription;

    private String tone;

    private Integer expertiseLevel;

    private Integer friendlinessLevel;

    private Integer citationPreference;

    private String knowledgeOutline;

    private String responseGuidelines;

    private String sampleQuestions;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}

