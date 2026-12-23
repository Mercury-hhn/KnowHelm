package com.example.learning.auth.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 登录响应，返回访问/刷新令牌及角色信息。
 */
public record LoginResponse(
    String accessToken,
    String refreshToken,
    long expiresAt,
    long refreshExpiresAt,
    String role,
    boolean rolePending) {

    @JsonProperty("token")
    public String legacyToken() {
        return accessToken;
    }
}
