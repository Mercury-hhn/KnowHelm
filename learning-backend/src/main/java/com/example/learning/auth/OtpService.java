package com.example.learning.auth;

import com.example.learning.audit.AuditEventType;
import com.example.learning.audit.AuditService;
import com.example.learning.auth.otp.OtpSender;
import com.example.learning.auth.otp.OtpStore;
import com.example.learning.common.exception.BizException;
import com.example.learning.security.OtpRateLimiter;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.RandomStringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;

/**
 * OTP 服务：负责验证码生成、存储与验证。
 *
 * SECURITY-07: 集成OtpRateLimiter防止暴力破解
 * SECURITY-09: 集成AuditService记录OTP验证事件
 */
@Slf4j
@Service
public class OtpService {

    private static final Pattern CN_MOBILE_PATTERN = Pattern.compile("^1[3-9]\\d{9}$");

    private final OtpStore otpStore;
    private final List<OtpSender> otpSenders;
    private final OtpRateLimiter otpRateLimiter;
    private final AuditService auditService;
    private final int expireMinutes;
    private final int rateLimitSeconds;
    private final int ipRateLimitSeconds;

    public OtpService(OtpStore otpStore,
                      List<OtpSender> otpSenders,
                      OtpRateLimiter otpRateLimiter,
                      AuditService auditService,
                      @Value("${otp.expireMinutes}") int expireMinutes,
                      @Value("${otp.rateLimitSeconds}") int rateLimitSeconds,
                      @Value("${otp.ipRateLimitSeconds:0}") int ipRateLimitSeconds) {
        this.otpStore = otpStore;
        this.otpSenders = otpSenders;
        this.otpRateLimiter = otpRateLimiter;
        this.auditService = auditService;
        this.expireMinutes = expireMinutes;
        this.rateLimitSeconds = rateLimitSeconds;
        this.ipRateLimitSeconds = ipRateLimitSeconds;
    }

    private static final java.security.SecureRandom SECURE_RANDOM = new java.security.SecureRandom();

    private String generateNumericOtp() {
        return String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
    }

    /**
     * 发送验证码。
     */
    public void send(String channel, String receiver, String clientIp) {
        validateReceiver(channel, receiver);
        if (otpStore.rateLimit(receiver, rateLimitSeconds)) {
            throw new BizException(429, "请求过于频繁，请稍后再试");
        }
        if (ipRateLimitSeconds > 0 && StringUtils.hasText(clientIp)
            && otpStore.rateLimitIp(clientIp, ipRateLimitSeconds)) {
            throw new BizException(429, "您操作过于频繁，请放松一下再尝试");
        }
        String code = generateNumericOtp();
        otpStore.save(channel, receiver, code, Duration.ofMinutes(expireMinutes));
        log.info("[SECURITY][OTP] issued channel={} receiver={} ip={}", channel, maskReceiver(receiver), maskIp(clientIp));
        OtpSender sender = resolveSender(channel);
        try {
            sender.send(channel, receiver, code);
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("发送验证码失败 channel:{} receiver:{}", channel, maskReceiver(receiver), ex);
            throw new BizException(500, "验证码发送失败，请稍后重试");
        }
    }

    /**
     * 校验并消费验证码。
     *
     * SECURITY-07: 集成速率限制，防止暴力破解
     * SECURITY-09: 记录验证失败和成功的审计日志
     *
     * @param channel 渠道（sms或email）
     * @param receiver 接收者（手机号或邮箱）
     * @param code 验证码
     * @param clientIp 客户端IP地址
     */
    public void verify(String channel, String receiver, String code, String clientIp) {
        // SECURITY-07: 检查是否被速率限制锁定
        if (otpRateLimiter.isBlocked(receiver, clientIp)) {
            long remaining = otpRateLimiter.getRemainingLockSeconds(receiver);

            // SECURITY-09: 记录因速率限制被阻止的验证尝试
            auditService.logSync(
                AuditEventType.OTP_VERIFY_FAILED,
                null,
                receiver,
                "auth:otp:verify",
                "RATE_LIMITED",
                false,
                String.format("OTP verification blocked due to rate limit. Channel: %s, IP: %s, Remaining: %ds",
                    channel, maskIp(clientIp), remaining)
            );

            throw new BizException(429, "验证失败次数过多，请" + remaining + "秒后重试");
        }

        // 验证OTP
        if (!otpStore.consume(channel, receiver, code)) {
            // SECURITY-07: 记录失败次数
            otpRateLimiter.recordFailure(receiver, clientIp);

            // SECURITY-09: 记录OTP验证失败
            auditService.logAsync(
                AuditEventType.OTP_VERIFY_FAILED,
                null,
                receiver,
                "auth:otp:verify",
                channel.toUpperCase(),
                false,
                String.format("Invalid or expired OTP code. IP: %s", maskIp(clientIp))
            );

            throw new BizException(400, "验证码无效或已过期");
        }

        // SECURITY-07: 验证成功，清除失败计数
        otpRateLimiter.clearFailures(receiver, clientIp);

        // SECURITY-09: 记录OTP验证成功
        auditService.logAsync(
            AuditEventType.OTP_VERIFY_SUCCESS,
            null,
            receiver,
            "auth:otp:verify",
            channel.toUpperCase(),
            true,
            String.format("OTP verified successfully. Channel: %s, IP: %s", channel, maskIp(clientIp))
        );
    }

    private String maskIp(String ip) {
        if (ip == null || ip.isEmpty() || "0:0:0:0:0:0:0:1".equals(ip)) {
            return "local";
        }
        int lastDot = ip.lastIndexOf('.');
        if (lastDot > 0) {
            return ip.substring(0, lastDot) + ".x";
        }
        return ip;
    }

    private void validateReceiver(String channel, String receiver) {
        if ("sms".equalsIgnoreCase(channel)) {
            if (!CN_MOBILE_PATTERN.matcher(receiver).matches()) {
                throw new BizException(400, "手机号格式不正确");
            }
        } else if ("email".equalsIgnoreCase(channel)) {
            try {
                InternetAddress address = new InternetAddress(receiver);
                address.validate();
            } catch (AddressException ex) {
                throw new BizException(400, "邮箱格式不正确");
            }
        } else {
            throw new BizException(400, "暂不支持的验证码渠道");
        }
    }

    private OtpSender resolveSender(String channel) {
        return otpSenders.stream()
            .filter(sender -> sender.supports(channel))
            .findFirst()
            .orElseThrow(() -> new BizException(500, "未找到适配的验证码发送通道"));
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
