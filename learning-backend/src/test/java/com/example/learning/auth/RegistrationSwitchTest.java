package com.example.learning.auth;

import com.example.learning.common.exception.BizException;
import com.example.learning.common.exception.GlobalExceptionHandler;
import com.example.learning.auth.controller.AuthController;
import com.example.learning.modules.admin.entity.AdminSettings;
import com.example.learning.modules.admin.mapper.AdminSettingsMapper;
import com.example.learning.modules.admin.service.AdminSettingsService;
import com.example.learning.modules.admin.service.AdminUserStatusService;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.mapper.UserMapper;
import com.example.learning.modules.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessResourceFailureException;
import com.example.learning.security.LoginRateLimiter;
import com.example.learning.security.TokenService;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RegistrationSwitchTest {
    private final UserMapper users = mock(UserMapper.class);
    private final AdminSettingsMapper settingsMapper = mock(AdminSettingsMapper.class);
    private final AdminSettingsService settingsService = new AdminSettingsService(settingsMapper);
    private final UserService service = new UserService(users, settingsService,
        mock(com.example.learning.audit.AuditService.class));

    @ParameterizedTest
    @ValueSource(strings = {"email", "sms"})
    void disabledRejectsNewOtpUsersBeforeInsertion(String channel) {
        disabled();
        assertThatThrownBy(() -> service.getOrCreate(channel, receiver(channel)))
            .isInstanceOfSatisfying(BizException.class, error -> assertThat(error.getCode()).isEqualTo(403));
        verify(users, never()).insert(any(User.class));
        verify(users, never()).selectCount(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"email", "sms"})
    void existingOtpUsersRemainAbleToLogin(String channel) {
        User existing = new User();
        existing.setId(7L);
        existing.setRole("STUDENT");
        when(users.selectOne(any())).thenReturn(existing);
        assertThat(service.getOrCreate(channel, receiver(channel))).isSameAs(existing);
        verifyNoInteractions(settingsMapper);
        verify(users, never()).insert(any(User.class));
    }

    @Test
    void enabledPreservesPendingUserCreationAndRuntimeChangesApply() {
        AdminSettings settings = disabled();
        settings.setAllowRegistration(true);
        when(users.insertOtpEmailIfAbsent(any(User.class))).thenAnswer(invocation -> 1);
        when(users.insertOtpPhoneIfAbsent(any(User.class))).thenAnswer(invocation -> 1);
        User created = service.getOrCreate("email", "new@example.com");
        assertThat(created.getRole()).isEqualTo("PENDING");
        assertThat(created.getEmail()).isEqualTo("new@example.com");
        verify(users).insertOtpEmailIfAbsent(created);
        settings.setAllowRegistration(false);
        assertThatThrownBy(() -> service.getOrCreate("sms", "13800000001"))
            .isInstanceOf(BizException.class);
        verify(users, times(1)).insertOtpEmailIfAbsent(any(User.class));
    }

    @Test
    void absentAndNullSettingsKeepExistingEnabledDefaultWithoutWrites() {
        settingsService.requireRegistrationAllowed();
        when(settingsMapper.selectCurrentById(1L)).thenReturn(new AdminSettings());
        settingsService.requireRegistrationAllowed();
        verify(settingsMapper, never()).insert(any(AdminSettings.class));
    }

    @Test
    void settingsReadFailureCannotCreateNewUser() {
        when(settingsMapper.selectCurrentById(1L))
            .thenThrow(new DataAccessResourceFailureException("unavailable"));
        assertThatThrownBy(() -> service.getOrCreate("email", "new@example.com"))
            .isInstanceOf(DataAccessResourceFailureException.class);
        verify(users, never()).insert(any(User.class));
    }

    @Test
    void concurrentConflictReusesCommittedOtpUser() {
        User raced = new User();
        raced.setId(22L);
        raced.setEmail("new@example.com");
        when(users.insertOtpEmailIfAbsent(any(User.class))).thenReturn(0);
        when(users.selectOne(any())).thenReturn(null, raced);

        assertThat(service.getOrCreate("email", "new@example.com")).isSameAs(raced);
        verify(users).insertOtpEmailIfAbsent(any(User.class));
    }

    @Test
    void adminProvisioningDoesNotUsePublicRegistrationSwitch() {
        User created = service.createByAdmin("managed", "Managed", null, null, "STUDENT", null);
        assertThat(created.getUsername()).isEqualTo("managed");
        verify(users).insert(created);
        verifyNoInteractions(settingsMapper);
    }

    @Test
    void otpEndpointReportsDisabledRegistrationWithoutIssuingTokens() throws Exception {
        disabled();
        OtpService otp = mock(OtpService.class);
        TokenService tokens = mock(TokenService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new AuthController(otp, service, tokens,
            mock(PasswordEncoder.class), mock(LoginRateLimiter.class), mock(AdminUserStatusService.class),
            mock(com.example.learning.audit.AuditService.class)))
            .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(post("/api/auth/otp/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"channel\":\"email\",\"receiver\":\"new@example.com\",\"code\":\"123456\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(403));
        verify(otp).verify(eq("email"), eq("new@example.com"), eq("123456"), anyString());
        verifyNoInteractions(tokens);
        verify(users, never()).insert(any(User.class));
    }

    @Test
    void invalidOtpNeverReachesRegistrationOrTokenIssuance() throws Exception {
        OtpService otp = mock(OtpService.class);
        TokenService tokens = mock(TokenService.class);
        doThrow(new BizException(400, "验证码无效")).when(otp).verify(anyString(), anyString(), anyString(), anyString());
        var mvc = MockMvcBuilders.standaloneSetup(new AuthController(otp, service, tokens,
            mock(PasswordEncoder.class), mock(LoginRateLimiter.class), mock(AdminUserStatusService.class),
            mock(com.example.learning.audit.AuditService.class)))
            .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(post("/api/auth/otp/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"channel\":\"email\",\"receiver\":\"new@example.com\",\"code\":\"wrong\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(400));
        verifyNoInteractions(users, settingsMapper, tokens);
    }

    private AdminSettings disabled() {
        AdminSettings settings = new AdminSettings();
        settings.setAllowRegistration(false);
        when(settingsMapper.selectCurrentById(1L)).thenReturn(settings);
        return settings;
    }

    private String receiver(String channel) {
        return "email".equals(channel) ? "new@example.com" : "13800000001";
    }
}
