package com.example.learning.audit;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableField;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 安全审计日志实体
 * 修复 SECURITY-09: 安全事件日志不足
 */
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Data
@TableName("audit_logs")
public class AuditLog {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("event_type")
    private String eventType;

    @TableField("user_id")
    private Long userId;

    @TableField("username")
    private String username;

    @TableField("ip_address")
    private String ipAddress;

    @TableField("user_agent")
    private String userAgent;

    @TableField("details")
    private String details;

    @TableField("resource")
    private String resource;

    @TableField("action")
    private String action;

    @TableField("success")
    private Boolean success;

    @TableField("failure_reason")
    private String failureReason;

    @TableField("timestamp")
    private LocalDateTime timestamp;
}
