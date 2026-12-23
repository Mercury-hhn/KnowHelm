package com.example.learning.auth.otp;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 测试环境下的 OTP Mock 发送器。
 */
@Slf4j
@Component
@Profile("test")
public class MockOtpSender implements OtpSender {

    @Override
    public boolean supports(String channel) {
        return true;
    }

    @Override
    public void send(String channel, String receiver, String code) {
        log.debug("[MockOtpSender] channel:{} receiver:{} accepted", channel, maskReceiver(receiver));
    }

    private String maskReceiver(String receiver) {
        if (receiver == null || receiver.isBlank()) {
            return "unknown";
        }
        if (receiver.contains("@")) {
            String[] parts = receiver.split("@", 2);
            String name = parts[0];
            String masked = name.length() <= 2 ? name.charAt(0) + "***" : name.substring(0, 2) + "***";
            return masked + "@" + parts[1];
        }
        if (receiver.length() > 4) {
            return receiver.substring(0, 3) + "***" + receiver.substring(receiver.length() - 2);
        }
        return "***" + receiver.charAt(receiver.length() - 1);
    }
}
