package com.example.learning.modules.admin.model;
import lombok.Data;

import jakarta.validation.constraints.NotNull;

/**
 * 管理端切换用户启用状态请求。
 */
@Data
public class AdminUserStatusUpdateRequest {

    @NotNull
    private Boolean enabled;
}
