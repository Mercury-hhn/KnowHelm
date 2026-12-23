package com.example.learning.modules.cms.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 课程评分实体。
 */
@Data
@TableName("course_rating")
public class CourseRating {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long courseId;

    private Long userId;

    private Integer score;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
