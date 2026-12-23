package com.example.learning.modules.quiz.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@Data
@TableName("quiz")
public class Quiz {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long courseId;
    private Long classId;
    private Long sectionId;
    private String title;
    private String description;
    private Integer durationMinutes;
    private LocalDateTime startAt;
    private LocalDateTime endAt;
    private String status;
    private Boolean shuffleQuestions;
    private Long createdBy;
    private LocalDateTime createdAt;
}
