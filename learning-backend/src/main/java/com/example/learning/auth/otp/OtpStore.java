package com.example.learning.auth.otp;

import java.time.Duration;
import java.util.Optional;

/**
 * OTP 存储抽象：统一验证码的缓存、查询与删除逻辑，默认使用 Redis 实现。
 */
public interface OtpStore {

    /**
     * 根据收件人触发速率限制，返回 true 表示已达到限制。
     */
    boolean rateLimit(String receiver, int seconds);

    /**
     * 根据客户端 IP 做基础限流，返回 true 表示拒绝。
     */
    boolean rateLimitIp(String clientIp, int seconds);

    /**
     * 保存验证码并设置有效期。
     */
    void save(String channel, String receiver, String code, Duration ttl);

    /**
     * 查询验证码。
     */
    Optional<String> get(String channel, String receiver);

    /**
     * 校验并删除验证码。
     */
    boolean consume(String channel, String receiver, String code);
}
