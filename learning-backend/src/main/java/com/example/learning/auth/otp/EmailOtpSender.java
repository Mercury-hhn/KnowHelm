package com.example.learning.auth.otp;
import lombok.Data;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 邮箱验证码发送器：默认使用 JavaMail，失败时回退到控制台输出。
 */
@Slf4j
@Component
@Data
@Profile("!test")
public class EmailOtpSender implements OtpSender {

    private final JavaMailSender mailSender;
    private final String from;
    private final String subject;
    private final boolean mock;

    public EmailOtpSender(JavaMailSender mailSender,
                          @Value("${otp.email.from}") String from,
                          @Value("${otp.email.subject:Smart Learning OTP}") String subject,
                          @Value("${otp.email.mock:false}") boolean mock) {
        this.mailSender = mailSender;
        this.from = from;
        this.subject = subject;
        this.mock = mock;
    }

    @Override
    public boolean supports(String channel) {
        return "email".equalsIgnoreCase(channel);
    }

    @Override
    public void send(String channel, String receiver, String code) {
        if (mock || !StringUtils.hasText(from)) {
            log.warn("[Email OTP][MOCK] delivery skipped receiver:{}", maskReceiver(receiver));
            return;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(receiver);
        message.setSubject(subject);
        message.setText(String.format("Your verification code is %s, valid for 10 minutes. Do not share it.", code));
        try {
            mailSender.send(message);
            log.info("[Email OTP] receiver:{} sent", maskReceiver(receiver));
        } catch (MailException ex) {
            log.warn("Email OTP send failed receiver:{}", maskReceiver(receiver), ex);
        }
    }

    private String maskReceiver(String receiver) {
        if (!StringUtils.hasText(receiver)) {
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
