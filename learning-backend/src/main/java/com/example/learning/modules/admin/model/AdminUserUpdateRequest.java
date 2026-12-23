package com.example.learning.modules.admin.model;
import lombok.Data;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;

/**
 * 管理端更新用户资料请求。
 */
@Data
public class AdminUserUpdateRequest {

    private String nickname;

    @Email
    private String email;

    @Pattern(regexp = "STUDENT|TEACHER|ADMIN|PENDING", message = "角色不合法")
    private String role;
}
