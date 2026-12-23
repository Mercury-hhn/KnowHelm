package com.example.learning.auth.dto;

/**
 * 注销请求，可选传递刷新令牌用于一并吊销。
 */
public record LogoutRequest(String refreshToken) {
}
