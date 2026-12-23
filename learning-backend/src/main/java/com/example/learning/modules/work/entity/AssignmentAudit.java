package com.example.learning.modules.work.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 作业操作审计记录。
 */
@Data
@TableName("assignment_audit")
public class AssignmentAudit {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long assignmentId;

    private Long submissionId;

    private Long operatorId;

    private String action;

    private String source;

    private BigDecimal beforeScore;

    private BigDecimal afterScore;

    private String beforeState;

    private String afterState;

    private String message;

    private Boolean aiUsed;

    private LocalDateTime createdAt;
}
