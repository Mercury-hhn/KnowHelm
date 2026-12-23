package com.example.learning.auth.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 密码找回 - 发送验证码请求。
 */
public record PasswordForgotRequest(@NotBlank String channel,
                                    @NotBlank String receiver) {
}
