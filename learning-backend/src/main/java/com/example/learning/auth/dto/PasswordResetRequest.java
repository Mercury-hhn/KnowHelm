package com.example.learning.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 密码找回 - 验证并重置密码请求。
 */
public record PasswordResetRequest(@NotBlank String channel,
                                   @NotBlank String receiver,
                                   @NotBlank String code,
                                   @NotBlank @Size(min = 8, max = 64) String newPassword) {
}
