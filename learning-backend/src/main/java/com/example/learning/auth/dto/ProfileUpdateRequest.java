package com.example.learning.auth.dto;

import jakarta.validation.constraints.Size;

/**
 * 请求体：用户更新基本资料（目前仅昵称）。
 */
public record ProfileUpdateRequest(@Size(max = 50) String nickname) {
}
