package com.example.learning.auth.otp;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 短信通道暂时采用本地 Mock。
 */
@Slf4j
@Component
@Profile("!test")
public class ConsoleSmsOtpSender implements OtpSender {

    @Override
    public boolean supports(String channel) {
        return "sms".equalsIgnoreCase(channel);
    }

    @Override
    public void send(String channel, String receiver, String code) {
        log.warn("[SMS OTP][MOCK] delivery skipped receiver:{}", maskReceiver(receiver));
    }

    private String maskReceiver(String receiver) {
        if (receiver == null || receiver.isBlank()) {
            return "unknown";
        }
        if (receiver.length() > 4) {
            return receiver.substring(0, 3) + "***" + receiver.substring(receiver.length() - 2);
        }
        return "***" + receiver.charAt(receiver.length() - 1);
    }
}
