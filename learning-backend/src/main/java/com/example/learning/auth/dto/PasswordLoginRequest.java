package com.example.learning.auth.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 账号密码登录请求。
 */
public record PasswordLoginRequest(@NotBlank String account,
                                   @NotBlank String password) {
}
