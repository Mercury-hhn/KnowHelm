package com.example.learning.modules.admin.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 管理端系统设置实体。
 */
@Data
@TableName("admin_settings")
public class AdminSettings {

    @TableId(type = IdType.INPUT)
    private Long id;

    private String platformName;

    private String description;

    private String contactEmail;

    private Boolean allowRegistration;

    private Boolean enableAi;

    private Boolean maintenanceMode;

    private String teacherInviteCode;

    private LocalDateTime updatedAt;

    private Long updatedBy;
}
