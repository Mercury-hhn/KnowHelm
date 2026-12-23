package com.example.learning.auth.otp;

/**
 * OTP 发送通道接口，支持按渠道分发。
 */
public interface OtpSender {

    /**
     * 当前 Sender 是否支持指定渠道。
     */
    boolean supports(String channel);

    /**
     * 发送验证码。
     */
    void send(String channel, String receiver, String code);
}
