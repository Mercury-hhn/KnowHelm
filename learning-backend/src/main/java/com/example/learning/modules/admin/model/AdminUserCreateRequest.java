package com.example.learning.modules.admin.model;
import lombok.Data;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 管理端创建用户请求。
 */
@Data
public class AdminUserCreateRequest {

    @NotBlank(message = "用户名不能为空")
    @Size(max = 32, message = "用户名长度不能超过 32 位")
    private String username;

    @Size(max = 32, message = "昵称长度不能超过 32 位")
    private String nickname;

    @Email(message = "邮箱格式不正确")
    private String email;

    @Pattern(regexp = "^$|^1\\d{10}$", message = "手机号格式不正确")
    private String phone;

    @Pattern(regexp = "STUDENT|TEACHER|ADMIN|PENDING", message = "角色不合法")
    private String role;

    @Size(min = 6, max = 64, message = "密码长度需在 6-64 位之间")
    private String password;
}
