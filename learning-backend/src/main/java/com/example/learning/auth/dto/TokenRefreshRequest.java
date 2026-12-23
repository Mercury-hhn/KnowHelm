package com.example.learning.auth.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 刷新令牌请求。
 */
public record TokenRefreshRequest(@NotBlank String refreshToken) {
}
