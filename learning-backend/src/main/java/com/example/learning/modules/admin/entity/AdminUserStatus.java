package com.example.learning.modules.admin.entity;
import lombok.Data;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 管理端用户启停状态持久化实体。
 */
@Data
@TableName("admin_user_status")
public class AdminUserStatus {

    @TableId(value = "user_id", type = IdType.INPUT)
    private Long userId;

    private Boolean enabled;

    private LocalDateTime updatedAt;
}
