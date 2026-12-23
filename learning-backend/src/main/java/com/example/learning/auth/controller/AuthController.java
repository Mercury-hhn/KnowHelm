package com.example.learning.auth.controller;

import lombok.extern.slf4j.Slf4j;

import com.example.learning.audit.AuditEventType;
import com.example.learning.audit.AuditService;
import com.example.learning.auth.OtpService;
import com.example.learning.auth.PasswordPolicy;
import com.example.learning.auth.dto.LoginResponse;
import com.example.learning.auth.dto.LogoutRequest;
import com.example.learning.auth.dto.OtpLoginRequest;
import com.example.learning.auth.dto.OtpSendRequest;
import com.example.learning.auth.dto.PasswordForgotRequest;
import com.example.learning.auth.dto.PasswordLoginRequest;
import com.example.learning.auth.dto.PasswordResetRequest;
import com.example.learning.auth.dto.ProfileUpdateRequest;
import com.example.learning.auth.dto.RoleUpdateRequest;
import com.example.learning.auth.dto.TokenRefreshRequest;
import com.example.learning.common.exception.BizException;
import com.example.learning.common.model.ApiResponse;
import com.example.learning.modules.admin.service.AdminUserStatusService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import com.example.learning.security.LoginRateLimiter;
import com.example.learning.security.TokenService;
import com.example.learning.security.TokenService.TokenPair;
import com.example.learning.security.TokenType;
import com.example.learning.common.util.SecurityUtils;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口：提供 OTP 发送、登录、刷新、注销与资料更新。
 */
@Slf4j
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final OtpService otpService;
    private final UserService userService;
    private final TokenService tokenService;
    private final PasswordEncoder passwordEncoder;
    private final LoginRateLimiter loginRateLimiter;
    private final AdminUserStatusService adminUserStatusService;
    private final AuditService auditService;

    public AuthController(OtpService otpService,
                          UserService userService,
                          TokenService tokenService,
                          PasswordEncoder passwordEncoder,
                          LoginRateLimiter loginRateLimiter,
                          AdminUserStatusService adminUserStatusService,
                          AuditService auditService) {
        this.otpService = otpService;
        this.userService = userService;
        this.tokenService = tokenService;
        this.passwordEncoder = passwordEncoder;
        this.loginRateLimiter = loginRateLimiter;
        this.adminUserStatusService = adminUserStatusService;
        this.auditService = auditService;
    }

    /**
     * 发送验证码。
     */
    @PostMapping("/otp/send")
    public ApiResponse<Void> send(@Valid @RequestBody OtpSendRequest req,
                                  HttpServletRequest request) {
        otpService.send(req.getChannel(), req.getReceiver(), request.getRemoteAddr());
        return ApiResponse.ok(null);
    }

    /**
     * OTP 登录。
     */
    @PostMapping("/otp/login")
    public ApiResponse<LoginResponse> login(@Valid @RequestBody OtpLoginRequest req,
                                           HttpServletRequest request) {
        String clientIp = request.getRemoteAddr();

        // SECURITY-07: OTP验证包含速率限制
        otpService.verify(req.getChannel(), req.getReceiver(), req.getCode(), clientIp);

        User user = userService.getOrCreate(req.getChannel(), req.getReceiver());
        if (!adminUserStatusService.isEnabled(user.getId())) {
            // SECURITY-09: 记录OTP登录失败审计日志（账户被禁用）
            auditService.logAsync(
                AuditEventType.LOGIN_FAILED,
                user.getId(),
                user.getUsername(),
                "auth:login",
                "OTP_LOGIN",
                false,
                "Account disabled. Channel: " + req.getChannel() + ", Receiver: " + req.getReceiver()
            );

            throw new BizException(403, "账号已被禁用，请联系管理员");
        }

        // SECURITY-09: 记录OTP登录成功审计日志
        auditService.logAsync(
            AuditEventType.LOGIN_SUCCESS,
            user.getId(),
            user.getUsername(),
            "auth:login",
            "OTP_LOGIN",
            true,
            "OTP login successful. Channel: " + req.getChannel()
        );

        return ApiResponse.ok(buildLoginResponse(tokenService.generateTokenPair(user)));
    }

    /**
     * 账号密码登录（含限流保护）。
     */
    @PostMapping("/password/login")
    public ApiResponse<LoginResponse> passwordLogin(@Valid @RequestBody PasswordLoginRequest req,
                                                     HttpServletRequest request) {
        String ip = request.getRemoteAddr();
        String account = req.account();

        // 检查是否被锁定
        if (loginRateLimiter.isBlocked(account, ip)) {
            long remaining = loginRateLimiter.getRemainingLockSeconds(account);

            // SECURITY-09: 记录登录失败审计日志（账户锁定）
            auditService.logAsync(
                AuditEventType.LOGIN_FAILED,
                null,
                account,
                "auth:login",
                "PASSWORD_LOGIN",
                false,
                "Account locked due to too many failed attempts. IP: " + ip
            );

            throw new BizException(429, "登录尝试次数过多，请 " + (remaining / 60 + 1) + " 分钟后再试");
        }

        User user = userService.findByAccount(account).orElse(null);
        if (user == null || user.getPasswordHash() == null
                || !passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            loginRateLimiter.recordFailure(account, ip);

            // SECURITY-09: 记录登录失败审计日志（凭证错误）
            auditService.logAsync(
                AuditEventType.LOGIN_FAILED,
                user != null ? user.getId() : null,
                account,
                "auth:login",
                "PASSWORD_LOGIN",
                false,
                "Invalid credentials. IP: " + ip
            );

            throw new BizException(401, "账号或密码错误");
        }
        if (!adminUserStatusService.isEnabled(user.getId())) {
            // SECURITY-09: 记录登录失败审计日志（账户被禁用）
            auditService.logAsync(
                AuditEventType.LOGIN_FAILED,
                user.getId(),
                user.getUsername(),
                "auth:login",
                "PASSWORD_LOGIN",
                false,
                "Account disabled. IP: " + ip
            );

            throw new BizException(403, "账号已被禁用，请联系管理员");
        }

        // 登录成功，清除失败计数
        loginRateLimiter.clearFailures(account, ip);

        // SECURITY-09: 记录登录成功审计日志
        auditService.logAsync(
            AuditEventType.LOGIN_SUCCESS,
            user.getId(),
            user.getUsername(),
            "auth:login",
            "PASSWORD_LOGIN",
            true,
            "Login successful. IP: " + ip
        );

        return ApiResponse.ok(buildLoginResponse(tokenService.generateTokenPair(user)));
    }

    /**
     * 刷新访问令牌。
     */
    @PostMapping("/token/refresh")
    public ApiResponse<LoginResponse> refresh(@Valid @RequestBody TokenRefreshRequest req) {
        return ApiResponse.ok(buildLoginResponse(tokenService.refreshToken(req.refreshToken())));
    }

    /**
     * 密码找回 - 第一步：发送验证码（复用 OTP 基础设施，含限流）。
     */
    @PostMapping("/password/forgot")
    public ApiResponse<Void> passwordForgot(@Valid @RequestBody PasswordForgotRequest req,
                                            HttpServletRequest request) {
        String channel = req.channel() == null ? "" : req.channel().toLowerCase();
        if (!"email".equals(channel) && !"sms".equals(channel)) {
            throw new BizException(400, "渠道必须为 email 或 sms");
        }
        // 校验用户存在（不存在也返回成功，避免枚举账号）
        if ("email".equals(channel)) {
            userService.findByEmail(req.receiver()).orElse(null);
        } else {
            userService.findByPhone(req.receiver()).orElse(null);
        }
        otpService.send(channel, req.receiver(), request.getRemoteAddr());
        return ApiResponse.ok(null);
    }

    /**
     * 密码找回 - 第二步：校验验证码并重置密码。
     */
    @PostMapping("/password/reset")
    public ApiResponse<Void> passwordReset(@Valid @RequestBody PasswordResetRequest req,
                                           HttpServletRequest request) {
        String channel = req.channel() == null ? "" : req.channel().toLowerCase();
        if (!"email".equals(channel) && !"sms".equals(channel)) {
            throw new BizException(400, "渠道必须为 email 或 sms");
        }
        PasswordPolicy.validate(req.newPassword());
        // P2-01: 先校验 OTP 再查询账号，避免未认证接口泄露邮箱/手机号是否注册
        String clientIp = request.getRemoteAddr();
        otpService.verify(channel, req.receiver(), req.code(), clientIp);

        User user = ("email".equals(channel)
            ? userService.findByEmail(req.receiver())
            : userService.findByPhone(req.receiver()))
            .orElseThrow(() -> new BizException(400, "账号或验证码不正确"));

        String encoded = passwordEncoder.encode(req.newPassword());
        userService.updatePassword(user.getId(), encoded);
        tokenService.revokeUserSessions(user.getId());
        loginRateLimiter.clearFailures(user.getUsername(), request.getRemoteAddr());
        log.info("[AUTH][PASSWORD_RESET] user={} channel={}", user.getId(), channel);
        return ApiResponse.ok(null);
    }

    /**
     * 注销当前会话，吊销访问与刷新令牌。
     */
    @PostMapping("/logout")
    public ApiResponse<Void> logout(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                    @RequestBody(required = false) LogoutRequest request) {
        if (StringUtils.hasText(authorization) && authorization.startsWith("Bearer ")) {
            String token = authorization.substring(7);
            safeBlacklist(token);
        }
        if (request != null && StringUtils.hasText(request.refreshToken())) {
            safeBlacklist(request.refreshToken());
        }
        return ApiResponse.ok(null);
    }

    private void safeBlacklist(String token) {
        try {
            tokenService.blacklist(token);
        } catch (JwtException | IllegalArgumentException ex) {
            // Invalid or expired tokens cannot establish a usable session.
            // Store failures must propagate instead of claiming revocation.
            log.debug("Ignoring invalid or expired token during logout");
        }
    }


    /**
     * 用户首次登录完成角色选择。
     */
    @PostMapping("/role")
    public ApiResponse<LoginResponse> selectRole(@Valid @RequestBody RoleUpdateRequest req,
                                                 Authentication authentication,
                                                 @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        Long userId = SecurityUtils.currentUserId(authentication);
        if ("TEACHER".equalsIgnoreCase(req.role()) && !StringUtils.hasText(req.inviteCode())) {
            throw new BizException(403, "选择教师角色必须提供有效的教师邀请码");
        }
        if (StringUtils.hasText(authorization) && authorization.startsWith("Bearer ")) {
            safeBlacklist(authorization.substring(7));
        }
        User user = userService.selectRole(userId, req.role(), req.inviteCode());
        TokenPair pair = tokenService.generateTokenPair(user);
        return ApiResponse.ok(buildLoginResponse(pair));
    }

    /**
     * 更新当前用户昵称。
     */
    @PutMapping("/profile")
    public ApiResponse<User> updateProfile(@Valid @RequestBody ProfileUpdateRequest req, Authentication authentication) {
        User user = userService.updateNickname(SecurityUtils.currentUserId(authentication), req.nickname());
        return ApiResponse.ok(user);
    }

    /**
     * 管理员更新任意用户昵称。
     */
    @PreAuthorize("hasAuthority('ADMIN')")
    @PutMapping("/profile/{userId}/nickname")
    public ApiResponse<User> adminUpdateNickname(@PathVariable Long userId,
                                                 @Valid @RequestBody ProfileUpdateRequest req) {
        User user = userService.updateNickname(userId, req.nickname());
        log.info("[AUTH][ADMIN][NICKNAME] user={} nickname={}", userId, req.nickname());
        return ApiResponse.ok(user);
    }

    /**
     * 获取当前用户信息。
     */
    @GetMapping("/profile")
    public ApiResponse<User> profile(Authentication authentication) {
        User user = userService.findById(SecurityUtils.currentUserId(authentication)).orElse(null);
        return ApiResponse.ok(user);
    }

    private LoginResponse buildLoginResponse(TokenPair pair) {
        boolean pending = pair.role() == null || "PENDING".equalsIgnoreCase(pair.role());
        return new LoginResponse(
            pair.accessToken(),
            pair.refreshToken(),
            pair.accessTokenExpireAt().toEpochMilli(),
            pair.refreshTokenExpireAt().toEpochMilli(),
            pair.role(),
            pending
        );
    }

}



